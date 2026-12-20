package com.junnio.villager.client.ui;

//? if >=1.21.11 {

import com.junnio.villager.client.Config;
import com.junnio.villager.client.CureTracker;
import com.junnio.villager.client.TradeCapture;
import com.junnio.villager.client.data.BedStore;
import com.junnio.villager.client.data.OfferRecord;
import com.junnio.villager.client.data.TradeStore;
import com.junnio.villager.client.data.VillagerRecord;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;

import java.util.ArrayList;
import java.util.List;

/** HUD: info about the villager under the crosshair, and the list of zombie villagers being cured. */
public final class HudOverlay {
    private HudOverlay() {}

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!Config.get().hudEnabled || mc.level == null || mc.player == null || mc.options.hideGui || mc.screen != null) return;
        renderCrosshairInfo(g, mc);
        renderCureList(g, mc);
    }

    private static void renderCrosshairInfo(GuiGraphics g, Minecraft mc) {
        Entity e = mc.crosshairPickEntity;
        if (e == null) return;
        if (Config.get().hudRequireShift && !mc.hasShiftDown()) return;
        List<Component> lines = new ArrayList<>();
        if (e instanceof Villager v) {
            MutableComponent head = TradeCapture.professionName(v).copy().withStyle(ChatFormatting.GOLD);
            String prof = TradeCapture.professionId(v);
            if (!prof.equals("minecraft:none") && !prof.equals("minecraft:nitwit")) {
                head.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                        .append(Component.translatable("merchant.level." + v.getVillagerData().level()).withStyle(ChatFormatting.YELLOW));
            }
            if (v.isBaby()) head.append(Component.translatable("villagerhelper.hud.baby").withStyle(ChatFormatting.AQUA));
            lines.add(head);
            lines.add(Component.translatable("villagerhelper.hud.health", (int) Math.ceil(v.getHealth()), (int) v.getMaxHealth())
                    .withStyle(ChatFormatting.GRAY));
            var info = com.junnio.villager.client.ServerLink.info(v);
            if (info != null && !info.zombie()) {
                addServerLines(lines, info);
            } else {
                lines.add(bedLine(v, mc));
            }
            addRecordLines(lines, TradeStore.get(v.getStringUUID()), mc);
        } else if (e instanceof WanderingTrader w) {
            lines.add(w.getName().copy().withStyle(ChatFormatting.GOLD));
            addRecordLines(lines, TradeStore.get(w.getStringUUID()), mc);
        } else if (e instanceof ZombieVillager zv) {
            lines.add(zv.getName().copy().withStyle(ChatFormatting.DARK_GREEN));
            CureTracker.Tracked t = CureTracker.tracked().get(zv.getUUID());
            var zinfo = com.junnio.villager.client.ServerLink.info(zv);
            if (zv.isConverting() && zinfo != null && zinfo.conversionTicks() >= 0) {
                lines.add(Component.translatable("villagerhelper.server.curing", CureTracker.formatTicks(zinfo.conversionTicks()))
                        .withStyle(ChatFormatting.GREEN));
            } else if (zv.isConverting() && t != null) {
                long el = mc.level.getGameTime() - t.startGameTime();
                lines.add(Component.translatable("villagerhelper.hud.curing", CureTracker.formatTicks(el),
                        CureTracker.formatTicks(CureTracker.MIN_TICKS - el), CureTracker.formatTicks(CureTracker.MAX_TICKS - el))
                        .withStyle(ChatFormatting.GREEN));
            } else {
                lines.add(Component.translatable("villagerhelper.hud.cure_hint").withStyle(ChatFormatting.GRAY));
            }
        } else {
            return;
        }
        int x = g.guiWidth() / 2 + 14;
        int y = g.guiHeight() / 2 + 6;
        TradeOverlay.drawPanel(g, mc.font, lines, x, y, g.guiWidth() - x - 2, g.guiHeight() - y - 40);
    }

    private static void addRecordLines(List<Component> lines, VillagerRecord rec, Minecraft mc) {
        if (rec == null || rec.offers.isEmpty()) {
            lines.add(Component.translatable("villagerhelper.hud.no_data").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        long mins = (System.currentTimeMillis() - rec.seenAtMillis) / 60000L;
        lines.add(Component.translatable("villagerhelper.hud.saved", mins).withStyle(ChatFormatting.DARK_GRAY));
        if (rec.note != null && !rec.note.isBlank()) {
            lines.add(Component.literal("✎ " + rec.note).withStyle(ChatFormatting.ITALIC, ChatFormatting.WHITE));
        }
        for (OfferRecord o : rec.offers) {
            MutableComponent l = Component.literal("• ").withStyle(ChatFormatting.DARK_GRAY);
            String name = o.enchantNames.isEmpty() ? o.resultName : String.join(", ", o.enchantNames);
            if (o.resultCount > 1) name = o.resultCount + "× " + name;
            l.append(Component.literal(name).withStyle(o.enchantNames.isEmpty() ? ChatFormatting.WHITE : ChatFormatting.LIGHT_PURPLE));
            l.append(Component.literal("  " + o.costAFinal + " " + shortItem(o.costAId)).withStyle(ChatFormatting.GREEN));
            if (o.costBId != null) l.append(Component.literal(" + " + o.costBCount + " " + shortItem(o.costBId)).withStyle(ChatFormatting.GREEN));
            if (o.outOfStock()) l.append(Component.translatable("villagerhelper.hud.out").withStyle(ChatFormatting.RED));
            lines.add(l);
        }
    }

    private static void addServerLines(List<Component> lines, com.junnio.villager.VillagerNet.VillagerInfo i) {
        lines.add(com.junnio.villager.client.ServerLink.breedLine(i));
        lines.add(com.junnio.villager.client.ServerLink.inventoryLine(i));
        lines.add(com.junnio.villager.client.ServerLink.posLine("villagerhelper.server.home", i.home(), i.homeReachable()));
        if (i.jobSite().isPresent() || i.potentialJobSite().isPresent()) {
            lines.add(com.junnio.villager.client.ServerLink.posLine("villagerhelper.server.job",
                    i.jobSite().isPresent() ? i.jobSite() : i.potentialJobSite(), i.jobReachable()));
        }
        lines.add(com.junnio.villager.client.ServerLink.bedsAroundLine(i));
        lines.add(Component.translatable("villagerhelper.server.restock", i.restocksToday(),
                CureTracker.formatTicks(i.ticksSinceRestock())).withStyle(ChatFormatting.GRAY));
        lines.add(com.junnio.villager.client.ServerLink.reputationLine(i));
        if (!i.activity().isEmpty()) {
            lines.add(Component.translatable("villagerhelper.server.activity", i.activity()).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static Component bedLine(Villager v, Minecraft mc) {
        if (v.isSleeping() && v.getSleepingPos().isPresent()) {
            var p = v.getSleepingPos().get();
            return Component.translatable("villagerhelper.hud.bed.sleeping", p.getX(), p.getY(), p.getZ()).withStyle(ChatFormatting.AQUA);
        }
        BedStore.Bed b = BedStore.get(v.getStringUUID());
        if (b == null) return Component.translatable("villagerhelper.hud.bed.unknown").withStyle(ChatFormatting.RED);
        long mins = (System.currentTimeMillis() - b.seenAtMillis) / 60000L;
        return Component.translatable("villagerhelper.hud.bed.known", b.x, b.y, b.z, mins).withStyle(ChatFormatting.AQUA);
    }

    private static String shortItem(String id) {
        if (id == null) return "";
        String s = id.startsWith("minecraft:") ? id.substring(10) : id;
        return switch (s) {
            case "emerald" -> "em";
            case "book" -> "book";
            default -> s;
        };
    }

    private static void renderCureList(GuiGraphics g, Minecraft mc) {
        if (!Config.get().cureTrackerEnabled || CureTracker.tracked().isEmpty()) return;
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("villagerhelper.hud.cure_title", CureTracker.tracked().size()).withStyle(ChatFormatting.GREEN));
        long now = mc.level.getGameTime();
        int n = 0;
        for (CureTracker.Tracked t : CureTracker.tracked().values()) {
            if (n++ >= 6) break;
            long el = now - t.startGameTime();
            int dist = (int) mc.player.position().distanceTo(t.lastPos());
            lines.add(Component.translatable("villagerhelper.hud.cure_line", dist, CureTracker.formatTicks(el),
                    CureTracker.formatTicks(CureTracker.MIN_TICKS), CureTracker.formatTicks(CureTracker.MAX_TICKS)).withStyle(ChatFormatting.GRAY));
        }
        TradeOverlay.drawPanel(g, mc.font, lines, 2, 2, 220, 120);
    }
}
//?}
