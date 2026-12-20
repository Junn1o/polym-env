package com.junnio.villager.client;

//? if >=1.21.11 {

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Simple JSON config stored at config/villagerhelper/config.json. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public boolean hudEnabled = true;
    public boolean tradeOverlayEnabled = true;
    public boolean cureTrackerEnabled = true;
    /** Wanted enchantments, e.g. "minecraft:mending" or "minecraft:efficiency 5" (minimum level). */
    public List<String> wishlist = new ArrayList<>();
    public int scanRadius = 48;
    public int scanHeight = 16;
    /** 0 = solid, 1..3 = more and more see-through. Cycled with a key. */
    public int opacityLevel = 0;
    /** Replant crops after harvesting (off by default: some servers forbid it). */
    public boolean autoReplant = false;
    /** Only show the villager HUD panel while Shift is held. */
    public boolean hudRequireShift = true;

    public static final float[] OPACITY = {1.0f, 0.75f, 0.5f, 0.25f};

    public float opacity() {
        return OPACITY[Math.floorMod(opacityLevel, OPACITY.length)];
    }

    public void cycleOpacity() {
        opacityLevel = Math.floorMod(opacityLevel + 1, OPACITY.length);
        save();
    }

    private static Config instance;

    public static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("villagerhelper");
    }

    public static Config get() {
        if (instance == null) load();
        return instance;
    }

    public static void load() {
        Path file = dir().resolve("config.json");
        try {
            if (Files.exists(file)) {
                instance = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Config.class);
            }
        } catch (Exception e) {
            VillagerClient.LOG.warn("Could not read config, using defaults", e);
        }
        if (instance == null) instance = new Config();
        if (instance.wishlist == null) instance.wishlist = new ArrayList<>();
        save();
    }

    public static void save() {
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve("config.json"), GSON.toJson(instance), StandardCharsets.UTF_8);
        } catch (IOException e) {
            VillagerClient.LOG.warn("Could not save config", e);
        }
    }
}
//?}
