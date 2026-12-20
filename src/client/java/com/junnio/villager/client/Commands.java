package com.junnio.villager.client;

//? if >=1.21.11 {

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.junnio.villager.client.data.OfferRecord;
import com.junnio.villager.client.data.TradeStore;
import com.junnio.villager.client.data.VillagerRecord;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/** Client-only /vh command. */
public final class Commands {
    private Commands() {}

    public static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(literal("vh")
                .executes(Commands::help)
                .then(literal("help").executes(Commands::help))
                .then(literal("menu").executes(c -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.execute(() -> mc.setScreen(new com.junnio.villager.client.ui.HelperScreen()));
                    return 1;
                }))
                .then(literal("find").then(argument("text", StringArgumentType.greedyString()).executes(Commands::find)))
                .then(literal("list").executes(Commands::list))
                .then(literal("scan").executes(c -> { VillageScanner.scanAndReport(Minecraft.getInstance()); return 1; }))
                .then(literal("hud").executes(c -> toggle(c, "hud")))
                .then(literal("shift").executes(c -> toggle(c, "shift")))
                .then(literal("overlay").executes(c -> toggle(c, "overlay")))
                .then(literal("cure").executes(c -> toggle(c, "cure")))
                .then(literal("path")
                        .executes(c -> { Minecraft mc = Minecraft.getInstance(); mc.execute(() -> PathSim.checkLookedAt(mc)); return 1; })
                        .then(literal("clear").executes(c -> { PathSim.clearVisuals(); return 1; })))
                .then(literal("replant").executes(c -> toggle(c, "replant")))
                .then(literal("note").then(argument("text", StringArgumentType.greedyString()).executes(Commands::note)))
                .then(literal("forget").executes(Commands::forget))
                .then(literal("clear").then(literal("confirm").executes(c -> {
                    int n = TradeStore.clear();
                    c.getSource().sendFeedback(Component.translatable("villagerhelper.cmd.cleared", n));
                    return 1;
                })))
                .then(literal("want")
                        .executes(Commands::wantList)
                        .then(literal("list").executes(Commands::wantList))
                        .then(literal("clear").executes(c -> {
                            Config.get().wishlist.clear();
                            Config.save();
                            return wantList(c);
                        }))
                        .then(literal("add").then(argument("enchant", StringArgumentType.greedyString()).executes(c -> {
                            String w = StringArgumentType.getString(c, "enchant").trim().toLowerCase(Locale.ROOT);
                            if (!w.isEmpty() && !Config.get().wishlist.contains(w)) Config.get().wishlist.add(w);
                            Config.save();
                            return wantList(c);
                        })))
                        .then(literal("remove").then(argument("enchant", StringArgumentType.greedyString()).executes(c -> {
                            String w = StringArgumentType.getString(c, "enchant").trim().toLowerCase(Locale.ROOT);
                            Config.get().wishlist.remove(w);
                            Config.save();
                            return wantList(c);
                        })))));
    }

    private static int help(CommandContext<FabricClientCommandSource> c) {
        for (int i = 1; i <= 12; i++) {
            c.getSource().sendFeedback(Component.translatable("villagerhelper.help." + i));
        }
        return 1;
    }

    private static int toggle(CommandContext<FabricClientCommandSource> c, String what) {
        Config cfg = Config.get();
        boolean v;
        switch (what) {
            case "hud" -> v = cfg.hudEnabled = !cfg.hudEnabled;
            case "shift" -> v = cfg.hudRequireShift = !cfg.hudRequireShift;
            case "overlay" -> v = cfg.tradeOverlayEnabled = !cfg.tradeOverlayEnabled;
            case "replant" -> v = cfg.autoReplant = !cfg.autoReplant;
            default -> v = cfg.cureTrackerEnabled = !cfg.cureTrackerEnabled;
        }
        Config.save();
        c.getSource().sendFeedback(Component.translatable("villagerhelper.cmd.toggle." + what,
                Component.translatable(v ? "options.on" : "options.off")));
        return 1;
    }

    private static int find(CommandContext<FabricClientCommandSource> c) {
        String q = StringArgumentType.getString(c, "text").toLowerCase(Locale.ROOT).trim();
        var player = Minecraft.getInstance().player;
        record Hit(VillagerRecord v, OfferRecord o, double dist) {}
        List<Hit> hits = new ArrayList<>();
        for (VillagerRecord v : TradeStore.all()) {
            for (OfferRecord o : v.offers) {
                String hay = (o.resultName + " " + o.resultId + " " + String.join(" ", o.enchantNames) + " "
                        + String.join(" ", o.enchants)).toLowerCase(Locale.ROOT);
                if (hay.contains(q)) {
                    double dist = player == null ? 0 : Math.sqrt(player.distanceToSqr(v.x + 0.5, v.y, v.z + 0.5));
                    hits.add(new Hit(v, o, dist));
                }
            }
        }
        if (hits.isEmpty()) {
            c.getSource().sendFeedback(Component.translatable("villagerhelper.cmd.find.none", q).withStyle(ChatFormatting.GRAY));
            return 0;
        }
        hits.sort(Comparator.comparingInt((Hit h) -> h.o().costAFinal).thenComparingDouble(Hit::dist));
        c.getSource().sendFeedback(Component.translatable("villagerhelper.cmd.find.header", hits.size(), q).withStyle(ChatFormatting.GOLD));
        int n = 0;
        for (Hit h : hits) {
            if (n++ >= 12) break;
            String what = h.o().enchantNames.isEmpty() ? h.o().resultName : String.join(", ", h.o().enchantNames);
            MutableComponent line = Component.literal("• " + what + " ").withStyle(ChatFormatting.LIGHT_PURPLE);
            line.append(Component.literal(h.o().costAFinal + " " + shortId(h.o().costAId)).withStyle(ChatFormatting.GREEN));
            line.append(Component.literal(" — " + h.v().professionName + " @ " + h.v().x + " " + h.v().y + " " + h.v().z
                    + " (" + (int) h.dist() + "m)").withStyle(ChatFormatting.GRAY));
            if (h.v().note != null && !h.v().note.isBlank()) line.append(Component.literal(" ✎ " + h.v().note).withStyle(ChatFormatting.WHITE));
            if (h.o().outOfStock()) line.append(Component.translatable("villagerhelper.hud.out").withStyle(ChatFormatting.RED));
            c.getSource().sendFeedback(line);
        }
        return hits.size();
    }

    private static int list(CommandContext<FabricClientCommandSource> c) {
        Map<String, Integer> byProf = new TreeMap<>();
        int total = 0;
        for (VillagerRecord v : TradeStore.all()) {
            byProf.merge(v.professionName == null ? "?" : v.professionName, 1, Integer::sum);
            total++;
        }
        c.getSource().sendFeedback(Component.translatable("villagerhelper.cmd.list.header", total, TradeStore.worldKey()).withStyle(ChatFormatting.GOLD));
        byProf.forEach((k, v) -> c.getSource().sendFeedback(Component.literal("  " + k + ": " + v)));
        return total;
    }

    private static Entity lookedAt(CommandContext<FabricClientCommandSource> c) {
        Entity e = Minecraft.getInstance().crosshairPickEntity;
        if (e == null) c.getSource().sendError(Component.translatable("villagerhelper.cmd.look_at_villager"));
        return e;
    }

    private static int note(CommandContext<FabricClientCommandSource> c) {
        Entity e = lookedAt(c);
        if (e == null) return 0;
        VillagerRecord r = TradeStore.get(e.getStringUUID());
        if (r == null) {
            c.getSource().sendError(Component.translatable("villagerhelper.cmd.no_record"));
            return 0;
        }
        r.note = StringArgumentType.getString(c, "text");
        TradeStore.put(r);
        c.getSource().sendFeedback(Component.translatable("villagerhelper.cmd.note_saved"));
        return 1;
    }

    private static int forget(CommandContext<FabricClientCommandSource> c) {
        Entity e = lookedAt(c);
        if (e == null) return 0;
        boolean ok = TradeStore.remove(e.getStringUUID());
        c.getSource().sendFeedback(Component.translatable(ok ? "villagerhelper.cmd.forgot" : "villagerhelper.cmd.no_record"));
        return ok ? 1 : 0;
    }

    private static int wantList(CommandContext<FabricClientCommandSource> c) {
        List<String> w = Config.get().wishlist;
        c.getSource().sendFeedback(Component.translatable("villagerhelper.cmd.want.header",
                w.isEmpty() ? "-" : String.join(", ", w)).withStyle(ChatFormatting.GOLD));
        return w.size();
    }

    private static String shortId(String id) {
        return id != null && id.startsWith("minecraft:") ? id.substring(10) : String.valueOf(id);
    }
}
//?}
