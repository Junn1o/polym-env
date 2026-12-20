package com.junnio.villager;

//? if >=1.21.11 {
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server side of Villager Helper: answers questions about villagers near the asking player
 * with data the vanilla protocol never sends (inventory, food, claimed bed and job site, restocks, gossip).
 * Read-only: it never changes a villager.
 */
public final class VillagerServer {
    private static final int ENTITY_COOLDOWN_TICKS = 4;
    private static final int VILLAGE_COOLDOWN_TICKS = 20;
    private static final int MAX_BED_PATHS = 12;

    private static final Map<UUID, Long> lastEntityQuery = new HashMap<>();
    private static final Map<UUID, Long> lastVillageQuery = new HashMap<>();

    private VillagerServer() {}

    public static void init() {
        VillagerNet.register();
        ServerPlayNetworking.registerGlobalReceiver(VillagerNet.EntityQuery.TYPE,
                (payload, context) -> onEntityQuery(context.player(), payload.entityId()));
        ServerPlayNetworking.registerGlobalReceiver(VillagerNet.VillageQuery.TYPE,
                (payload, context) -> onVillageQuery(context.player(), payload.radius()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            lastEntityQuery.remove(handler.getPlayer().getUUID());
            lastVillageQuery.remove(handler.getPlayer().getUUID());
        });
    }

    private static boolean rateLimited(Map<UUID, Long> map, ServerPlayer player, int ticks) {
        long now = player.level().getGameTime();
        Long last = map.get(player.getUUID());
        if (last != null && now - last < ticks && now >= last) return true;
        map.put(player.getUUID(), now);
        return false;
    }

    private static CompoundTag save(Entity e) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, e.registryAccess());
        e.saveWithoutId(out);
        return out.buildResult();
    }

    private static Optional<BlockPos> memoryPos(Villager v, MemoryModuleType<GlobalPos> type, ServerLevel level) {
        return v.getBrain().getMemory(type)
                .filter(g -> g.dimension().equals(level.dimension()))
                .map(GlobalPos::pos);
    }

    // ------------------------------------------------------------------ one villager

    private static void onEntityQuery(ServerPlayer player, int entityId) {
        if (rateLimited(lastEntityQuery, player, ENTITY_COOLDOWN_TICKS)) return;
        ServerLevel level = player.level();
        Entity e = level.getEntity(entityId);
        if (e == null || e.distanceTo(player) > VillagerNet.MAX_DISTANCE) return;

        if (e instanceof ZombieVillager zv) {
            int conv = zv.isConverting() ? save(zv).getIntOr("ConversionTime", -1) : -1;
            ServerPlayNetworking.send(player, new VillagerNet.VillagerInfo(entityId, true, conv, 0, 0, false, 0, false,
                    List.of(), Optional.empty(), false, Optional.empty(), false, Optional.empty(), 0, 0,
                    Optional.empty(), Optional.empty(), 0, 0, 0, new int[5], 0, ""));
            return;
        }
        if (!(e instanceof Villager v)) return;

        CompoundTag tag = save(v);
        int foodLevel = tag.getIntOr("FoodLevel", 0);
        SimpleContainer inv = v.getInventory();
        List<ItemStack> items = new ArrayList<>();
        int foodInInv = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            items.add(s.copy());
            Integer pts = Villager.FOOD_POINTS.get(s.getItem());
            if (pts != null) foodInInv += pts * s.getCount();
        }

        Optional<BlockPos> home = memoryPos(v, MemoryModuleType.HOME, level);
        Optional<BlockPos> job = memoryPos(v, MemoryModuleType.JOB_SITE, level);
        Optional<BlockPos> potential = memoryPos(v, MemoryModuleType.POTENTIAL_JOB_SITE, level);
        boolean homeOk = home.map(p -> PathCheck.canReach(level, v, p, 1)).orElse(false);
        boolean jobOk = job.map(p -> PathCheck.canReach(level, v, p, 1)).orElse(false);

        // Free beds the villager could pick for a baby (same search as VillagerMakeLove).
        PoiManager poi = level.getPoiManager();
        List<BlockPos> freeBeds = poi.getInRange(h -> h.is(PoiTypes.HOME), v.blockPosition(), PathCheck.RANGE, PoiManager.Occupancy.HAS_SPACE)
                .map(PoiRecord::getPos)
                .sorted(Comparator.comparingDouble(p -> p.distSqr(v.blockPosition())))
                .toList();
        int reachable = 0;
        Optional<BlockPos> bestBed = Optional.empty();
        Optional<BlockPos> badBed = Optional.empty();
        for (int i = 0; i < freeBeds.size() && i < MAX_BED_PATHS; i++) {
            BlockPos bed = freeBeds.get(i);
            if (PathCheck.canReach(level, v, bed, 1)) {
                reachable++;
                if (bestBed.isEmpty()) bestBed = Optional.of(bed);
            } else if (badBed.isEmpty()) {
                badBed = Optional.of(bed);
            }
        }

        UUID pid = player.getUUID();
        int[] gossip = new int[5];
        GossipType[] order = {GossipType.MAJOR_NEGATIVE, GossipType.MINOR_NEGATIVE, GossipType.MINOR_POSITIVE,
                GossipType.MAJOR_POSITIVE, GossipType.TRADING};
        for (int i = 0; i < order.length; i++) {
            GossipType t = order[i];
            int weighted = v.getGossips().getReputation(pid, g -> g == t);
            gossip[i] = t.weight == 0 ? 0 : weighted / t.weight;
        }
        int rep = v.getPlayerReputation(player);

        long lastRestock = tag.getLongOr("LastRestock", 0L);
        String activity = v.getBrain().getActiveNonCoreActivity().map(a -> a.getName()).orElse("");

        ServerPlayNetworking.send(player, new VillagerNet.VillagerInfo(entityId, false, -1, foodLevel, foodInInv,
                v.canBreed(), v.getAge(), v.isSleeping(), items, home, homeOk, job, jobOk, potential,
                freeBeds.size(), reachable, bestBed, badBed,
                tag.getIntOr("RestocksToday", 0), level.getGameTime() - lastRestock, v.getVillagerXp(), gossip, rep, activity));
    }

    // ------------------------------------------------------------------ the village around the player

    private static void onVillageQuery(ServerPlayer player, int requestedRadius) {
        if (rateLimited(lastVillageQuery, player, VILLAGE_COOLDOWN_TICKS)) return;
        ServerLevel level = player.level();
        int radius = Math.max(8, Math.min(VillagerNet.MAX_VILLAGE_RADIUS, requestedRadius));
        BlockPos center = player.blockPosition();
        PoiManager poi = level.getPoiManager();

        List<BlockPos> freeBeds = poi.getInRange(h -> h.is(PoiTypes.HOME), center, radius, PoiManager.Occupancy.HAS_SPACE)
                .map(PoiRecord::getPos).toList();
        List<BlockPos> claimedBeds = poi.getInRange(h -> h.is(PoiTypes.HOME), center, radius, PoiManager.Occupancy.IS_OCCUPIED)
                .map(PoiRecord::getPos).toList();
        List<VillagerNet.JobSite> freeJobs = poi.getInRange(VillagerProfession.ALL_ACQUIRABLE_JOBS, center, radius, PoiManager.Occupancy.HAS_SPACE)
                .map(r -> new VillagerNet.JobSite(r.getPos(), r.getPoiType().getRegisteredName())).toList();
        int claimedJobs = (int) poi.getCountInRange(VillagerProfession.ALL_ACQUIRABLE_JOBS, center, radius, PoiManager.Occupancy.IS_OCCUPIED);

        AABB box = new AABB(center).inflate(radius);
        List<VillagerNet.VillageEntry> villagers = new ArrayList<>();
        List<int[]> zombies = new ArrayList<>();
        for (Entity e : level.getEntities((Entity) null, box, x -> x instanceof Villager || x instanceof ZombieVillager)) {
            if (e instanceof Villager v) {
                int food = save(v).getIntOr("FoodLevel", 0);
                SimpleContainer inv = v.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    Integer pts = Villager.FOOD_POINTS.get(inv.getItem(i).getItem());
                    if (pts != null) food += pts * inv.getItem(i).getCount();
                }
                villagers.add(new VillagerNet.VillageEntry(v.getId(), v.isBaby(), food, v.canBreed(),
                        memoryPos(v, MemoryModuleType.HOME, level), memoryPos(v, MemoryModuleType.JOB_SITE, level)));
            } else if (e instanceof ZombieVillager zv && zv.isConverting()) {
                zombies.add(new int[]{zv.getId(), save(zv).getIntOr("ConversionTime", -1)});
            }
        }
        ServerPlayNetworking.send(player, new VillagerNet.VillageInfo(radius, freeBeds, claimedBeds, freeJobs, claimedJobs, villagers, zombies));
    }
}
//?}
