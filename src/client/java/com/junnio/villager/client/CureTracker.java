package com.junnio.villager.client;

//? if >=1.21.11 {

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks zombie villagers that are being cured (the client can see the "converting" flag).
 * Vanilla conversion takes 3600-6000 ticks (3-5 min), shorter with iron bars / beds nearby.
 */
public final class CureTracker {
    public static final int MIN_TICKS = 3600;
    public static final int MAX_TICKS = 6000;

    public record Tracked(UUID uuid, long startGameTime, Vec3 lastPos) {}

    private static final Map<UUID, Tracked> tracked = new LinkedHashMap<>();

    private CureTracker() {}

    public static Map<UUID, Tracked> tracked() {
        return tracked;
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            tracked.clear();
            return;
        }
        if (!Config.get().cureTrackerEnabled) return;
        long now = mc.level.getGameTime();
        Set<UUID> seen = new HashSet<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ZombieVillager zv && zv.isConverting()) {
                seen.add(zv.getUUID());
                Tracked old = tracked.get(zv.getUUID());
                tracked.put(zv.getUUID(), new Tracked(zv.getUUID(), old == null ? now : old.startGameTime(), zv.position()));
            }
        }
        var it = tracked.values().iterator();
        while (it.hasNext()) {
            Tracked t = it.next();
            if (seen.contains(t.uuid())) continue;
            it.remove();
            // Gone while we were close enough to see it: most likely it finished converting.
            if (mc.player.position().distanceTo(t.lastPos()) < 48) {
                mc.player.displayClientMessage(Component.translatable("villagerhelper.cure.done",
                        (int) t.lastPos().x, (int) t.lastPos().y, (int) t.lastPos().z,
                        formatTicks(now - t.startGameTime())).withStyle(ChatFormatting.GREEN), false);
            }
        }
    }

    public static String formatTicks(long ticks) {
        long s = Math.max(0, ticks) / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
//?}
