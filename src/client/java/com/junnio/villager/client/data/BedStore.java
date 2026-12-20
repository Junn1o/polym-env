package com.junnio.villager.client.data;

//? if >=1.21.11 {

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.junnio.villager.client.Config;
import com.junnio.villager.client.VillagerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BedBlock;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remembers which bed each villager was seen sleeping in. The server never sends a villager's
 * claimed bed, but it does send the sleeping position while the villager lies in bed.
 */
public final class BedStore {
    public static class Bed {
        public int x, y, z;
        public String dimension;
        public long seenAtMillis;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Map<String, Bed> beds = new LinkedHashMap<>();
    private static String currentKey;
    private static boolean dirty;
    private static int tickCounter;

    private BedStore() {}

    private static Path file(String key) {
        return Config.dir().resolve("beds").resolve(key + ".json");
    }

    public static void ensureLoaded() {
        String key = TradeStore.worldKey();
        if (key.equals(currentKey)) return;
        currentKey = key;
        beds = new LinkedHashMap<>();
        try {
            Path f = file(key);
            if (Files.exists(f)) {
                Map<String, Bed> loaded = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8),
                        new TypeToken<LinkedHashMap<String, Bed>>() {}.getType());
                if (loaded != null) beds = loaded;
            }
        } catch (Exception e) {
            VillagerClient.LOG.warn("Could not read bed store", e);
        }
    }

    public static void unload() {
        if (dirty) save();
        currentKey = null;
        beds = new LinkedHashMap<>();
    }

    public static Bed get(String uuid) {
        ensureLoaded();
        return beds.get(uuid);
    }

    /** Every second: record beds of sleeping villagers, drop beds that were broken. */
    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        if (++tickCounter % 20 != 0) return;
        ensureLoaded();
        String dim = mc.level.dimension().identifier().toString();
        long now = System.currentTimeMillis();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Villager v) || !v.isSleeping()) continue;
            v.getSleepingPos().ifPresent(pos -> {
                Bed old = beds.get(v.getStringUUID());
                if (old == null || old.x != pos.getX() || old.y != pos.getY() || old.z != pos.getZ()
                        || now - old.seenAtMillis > 60_000L) {
                    Bed b = new Bed();
                    b.x = pos.getX();
                    b.y = pos.getY();
                    b.z = pos.getZ();
                    b.dimension = dim;
                    b.seenAtMillis = now;
                    beds.put(v.getStringUUID(), b);
                    dirty = true;
                }
            });
        }
        // Forget beds that no longer exist (only where the chunk is loaded and close by).
        var it = beds.values().iterator();
        while (it.hasNext()) {
            Bed b = it.next();
            if (!dim.equals(b.dimension)) continue;
            BlockPos p = new BlockPos(b.x, b.y, b.z);
            if (mc.player.blockPosition().distSqr(p) > 64 * 64) continue;
            if (!mc.level.hasChunk(b.x >> 4, b.z >> 4)) continue;
            if (!(mc.level.getBlockState(p).getBlock() instanceof BedBlock)) {
                it.remove();
                dirty = true;
            }
        }
        if (dirty && tickCounter % 200 == 0) save();
    }

    public static void save() {
        if (currentKey == null) return;
        try {
            Path f = file(currentKey);
            Files.createDirectories(f.getParent());
            Files.writeString(f, GSON.toJson(beds), StandardCharsets.UTF_8);
            dirty = false;
        } catch (Exception e) {
            VillagerClient.LOG.warn("Could not save bed store", e);
        }
    }
}
//?}
