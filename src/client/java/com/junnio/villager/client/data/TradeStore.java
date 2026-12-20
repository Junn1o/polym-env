package com.junnio.villager.client.data;

//? if >=1.21.11 {

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.junnio.villager.client.Config;
import com.junnio.villager.client.VillagerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Saved villager trades, one JSON file per server / singleplayer world. */
public final class TradeStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Map<String, VillagerRecord> records = new LinkedHashMap<>();
    private static String currentKey = null;

    private TradeStore() {}

    public static String worldKey() {
        Minecraft mc = Minecraft.getInstance();
        ServerData server = mc.getCurrentServer();
        String key;
        if (server != null && server.ip != null) {
            key = "server_" + server.ip;
        } else if (mc.getSingleplayerServer() != null) {
            key = "sp_" + mc.getSingleplayerServer().getWorldData().getLevelName();
        } else {
            key = "unknown";
        }
        return key.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static Path file(String key) {
        return Config.dir().resolve("trades").resolve(key + ".json");
    }

    /** Make sure the store for the current world is loaded. */
    public static void ensureLoaded() {
        String key = worldKey();
        if (key.equals(currentKey)) return;
        currentKey = key;
        records = new LinkedHashMap<>();
        Path f = file(key);
        try {
            if (Files.exists(f)) {
                Map<String, VillagerRecord> loaded = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8),
                        new TypeToken<LinkedHashMap<String, VillagerRecord>>() {}.getType());
                if (loaded != null) records = loaded;
            }
        } catch (Exception e) {
            VillagerClient.LOG.warn("Could not read trade store {}", f, e);
        }
    }

    public static void unload() {
        currentKey = null;
        records = new LinkedHashMap<>();
    }

    public static VillagerRecord get(String uuid) {
        ensureLoaded();
        return records.get(uuid);
    }

    public static Collection<VillagerRecord> all() {
        ensureLoaded();
        return records.values();
    }

    public static void put(VillagerRecord record) {
        ensureLoaded();
        records.put(record.uuid, record);
        save();
    }

    public static boolean remove(String uuid) {
        ensureLoaded();
        boolean removed = records.remove(uuid) != null;
        if (removed) save();
        return removed;
    }

    public static int clear() {
        ensureLoaded();
        int n = records.size();
        records.clear();
        save();
        return n;
    }

    public static void save() {
        if (currentKey == null) return;
        Path f = file(currentKey);
        try {
            Files.createDirectories(f.getParent());
            Files.writeString(f, GSON.toJson(records), StandardCharsets.UTF_8);
        } catch (Exception e) {
            VillagerClient.LOG.warn("Could not save trade store {}", f, e);
        }
    }
}
//?}
