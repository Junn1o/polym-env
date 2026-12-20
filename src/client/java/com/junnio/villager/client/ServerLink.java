package com.junnio.villager.client;

//? if >=1.21.11 {
import com.junnio.villager.VillagerNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Talks to the Villager Helper server part when the server has polym-env installed
 * (always true in singleplayer). Without it, everything here stays empty and the
 * client-only features keep working.
 */
public final class ServerLink {
    public record Received<T>(T data, long atMillis) {}

    private static final Map<Integer, Received<VillagerNet.VillagerInfo>> infos = new HashMap<>();
    private static final Map<Integer, Long> lastAsked = new HashMap<>();
    private static Received<VillagerNet.VillageInfo> village;
    private static int pendingVerdict = -1;
    private static long highlightUntil;
    private static int tick;

    private ServerLink() {}

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(VillagerNet.VillagerInfo.TYPE, (payload, context) -> onInfo(payload));
        ClientPlayNetworking.registerGlobalReceiver(VillagerNet.VillageInfo.TYPE,
                (payload, context) -> village = new Received<>(payload, System.currentTimeMillis()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
    }

    public static void clear() {
        infos.clear();
        lastAsked.clear();
        village = null;
        pendingVerdict = -1;
        highlightUntil = 0;
    }

    /** Does the server run the Villager Helper server part? */
    public static boolean supported() {
        try {
            return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(VillagerNet.EntityQuery.TYPE);
        } catch (Exception e) {
            return false;
        }
    }

    /** Ask for fresh details about an entity, at most every half second per entity. */
    public static void request(Entity e) {
        if (!supported()) return;
        long now = System.currentTimeMillis();
        Long last = lastAsked.get(e.getId());
        if (last != null && now - last < 500) return;
        lastAsked.put(e.getId(), now);
        ClientPlayNetworking.send(new VillagerNet.EntityQuery(e.getId()));
    }

    /** Latest details about an entity, if they are recent. */
    public static VillagerNet.VillagerInfo info(Entity e) {
        Received<VillagerNet.VillagerInfo> r = infos.get(e.getId());
        if (r == null || System.currentTimeMillis() - r.atMillis() > 5000) return null;
        return r.data();
    }

    public static void requestVillage(int radius) {
        if (!supported()) return;
        ClientPlayNetworking.send(new VillagerNet.VillageQuery(radius));
    }

    public static Received<VillagerNet.VillageInfo> village() {
        return village;
    }

    /** After the next answer for this villager, print the server's breeding verdict in chat. */
    public static void verdictFor(Villager v) {
        if (!supported()) return;
        pendingVerdict = v.getId();
        lastAsked.remove(v.getId());
        request(v);
    }

    public static void highlightVillage(int seconds) {
        highlightUntil = System.currentTimeMillis() + seconds * 1000L;
    }

    private static void onInfo(VillagerNet.VillagerInfo info) {
        infos.put(info.entityId(), new Received<>(info, System.currentTimeMillis()));
        if (info.entityId() == pendingVerdict) {
            pendingVerdict = -1;
            printVerdict(info);
        }
    }

    // ------------------------------------------------------------------ texts shared by HUD and chat

    public static int foodTotal(VillagerNet.VillagerInfo i) {
        return i.foodLevel() + i.foodInInventory();
    }

    /** One line telling whether the villager can breed right now, and if not, why. */
    public static Component breedLine(VillagerNet.VillagerInfo i) {
        int food = foodTotal(i);
        if (i.age() < 0) {
            return Component.translatable("villagerhelper.server.baby", CureTracker.formatTicks(-i.age())).withStyle(ChatFormatting.AQUA);
        }
        if (i.age() > 0) {
            return Component.translatable("villagerhelper.server.cooldown", CureTracker.formatTicks(i.age())).withStyle(ChatFormatting.YELLOW);
        }
        if (food < 12) {
            int missing = 12 - food;
            return Component.translatable("villagerhelper.server.need_food", food, missing, (missing + 3) / 4).withStyle(ChatFormatting.RED);
        }
        if (i.canBreed()) {
            return Component.translatable("villagerhelper.server.ready", food).withStyle(ChatFormatting.GREEN);
        }
        return Component.translatable("villagerhelper.server.not_ready", food).withStyle(ChatFormatting.YELLOW);
    }

    public static Component inventoryLine(VillagerNet.VillagerInfo i) {
        List<String> parts = new ArrayList<>();
        for (var s : i.inventory()) {
            if (!s.isEmpty()) parts.add(s.getCount() + "× " + s.getHoverName().getString());
        }
        return parts.isEmpty()
                ? Component.translatable("villagerhelper.server.inv_empty").withStyle(ChatFormatting.GRAY)
                : Component.translatable("villagerhelper.server.inv", String.join(", ", parts)).withStyle(ChatFormatting.GRAY);
    }

    public static Component posLine(String key, java.util.Optional<BlockPos> pos, boolean reachable) {
        if (pos.isEmpty()) return Component.translatable(key + ".none").withStyle(ChatFormatting.RED);
        BlockPos p = pos.get();
        return Component.translatable(reachable ? key + ".ok" : key + ".bad", p.getX(), p.getY(), p.getZ())
                .withStyle(reachable ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    public static Component reputationLine(VillagerNet.VillagerInfo i) {
        int[] g = i.gossip(); // major_neg, minor_neg, minor_pos, major_pos, trading
        return Component.translatable("villagerhelper.server.rep", i.reputation(), g[3], g[2], g[4], g[1], g[0])
                .withStyle(i.reputation() > 0 ? ChatFormatting.GREEN : i.reputation() < 0 ? ChatFormatting.RED : ChatFormatting.GRAY);
    }

    public static Component bedsAroundLine(VillagerNet.VillagerInfo i) {
        return Component.translatable("villagerhelper.server.free_beds", i.freeBeds(), i.freeBedsReachable())
                .withStyle(i.freeBedsReachable() > 0 ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private static void printVerdict(VillagerNet.VillagerInfo i) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        player.displayClientMessage(Component.translatable("villagerhelper.server.header").withStyle(ChatFormatting.GOLD), false);
        player.displayClientMessage(breedLine(i), false);
        player.displayClientMessage(inventoryLine(i), false);
        player.displayClientMessage(posLine("villagerhelper.server.home", i.home(), i.homeReachable()), false);
        player.displayClientMessage(bedsAroundLine(i), false);
        i.nearestUnreachableFreeBed().ifPresent(p -> player.displayClientMessage(Component.translatable(
                "villagerhelper.path.bad_bed", p.getX(), p.getY(), p.getZ()).withStyle(ChatFormatting.RED), false));
        String verdict;
        ChatFormatting color;
        if (i.age() < 0) { verdict = "villagerhelper.path.verdict.baby"; color = ChatFormatting.YELLOW; }
        else if (foodTotal(i) < 12) { verdict = "villagerhelper.server.verdict.food"; color = ChatFormatting.RED; }
        else if (i.freeBeds() == 0) { verdict = "villagerhelper.path.verdict.nobed"; color = ChatFormatting.RED; }
        else if (i.freeBedsReachable() == 0) { verdict = "villagerhelper.path.verdict.path"; color = ChatFormatting.RED; }
        else if (i.age() > 0) { verdict = "villagerhelper.server.verdict.cooldown"; color = ChatFormatting.YELLOW; }
        else { verdict = "villagerhelper.server.verdict.partner"; color = ChatFormatting.GREEN; }
        player.displayClientMessage(Component.translatable(verdict).withStyle(color), false);
    }

    // ------------------------------------------------------------------ world markers

    private static final ParticleOptions JOB = new DustParticleOptions(0x40C8FF, 1.4f);
    private static final ParticleOptions FREE_BED = new DustParticleOptions(0x40FF60, 1.6f);
    private static final ParticleOptions FREE_JOB = new DustParticleOptions(0xFFD040, 1.6f);

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || !supported()) return;
        if (++tick % 10 != 0) return;
        // keep the HUD villager fresh and mark its bed and job site
        Entity e = mc.crosshairPickEntity;
        if (Config.get().hudEnabled && (e instanceof Villager || e instanceof ZombieVillager)) {
            request(e);
            VillagerNet.VillagerInfo i = info(e);
            if (i != null && !i.zombie()) {
                i.home().ifPresent(p -> mc.level.addAlwaysVisibleParticle(ParticleTypes.HAPPY_VILLAGER,
                        p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 0, 0, 0));
                i.jobSite().ifPresent(p -> mc.level.addAlwaysVisibleParticle(JOB,
                        p.getX() + 0.5, p.getY() + 1.2, p.getZ() + 0.5, 0, 0, 0));
            }
        }
        if (System.currentTimeMillis() < highlightUntil && village != null) {
            for (BlockPos p : village.data().freeBeds()) {
                mc.level.addAlwaysVisibleParticle(FREE_BED, p.getX() + 0.5, p.getY() + 0.9, p.getZ() + 0.5, 0, 0, 0);
            }
            for (VillagerNet.JobSite j : village.data().freeJobSites()) {
                BlockPos p = j.pos();
                mc.level.addAlwaysVisibleParticle(FREE_JOB, p.getX() + 0.5, p.getY() + 1.2, p.getZ() + 0.5, 0, 0, 0);
            }
        }
    }
}
//?}
