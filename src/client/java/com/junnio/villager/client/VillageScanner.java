package com.junnio.villager.client;

//? if >=1.21.11 {

import com.junnio.villager.client.data.BedStore;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Counts villagers, beds and job site blocks around the player. */
public final class VillageScanner {
    private VillageScanner() {}

    /** Job site block -> profession id. */
    private static final Map<Block, String> JOB_SITES = new LinkedHashMap<>();
    /** Profession id -> icon item (its job site). */
    public static final Map<String, Item> PROFESSION_ICONS = new LinkedHashMap<>();
    static {
        JOB_SITES.put(Blocks.BLAST_FURNACE, "minecraft:armorer");
        JOB_SITES.put(Blocks.SMOKER, "minecraft:butcher");
        JOB_SITES.put(Blocks.CARTOGRAPHY_TABLE, "minecraft:cartographer");
        JOB_SITES.put(Blocks.BREWING_STAND, "minecraft:cleric");
        JOB_SITES.put(Blocks.COMPOSTER, "minecraft:farmer");
        JOB_SITES.put(Blocks.BARREL, "minecraft:fisherman");
        JOB_SITES.put(Blocks.FLETCHING_TABLE, "minecraft:fletcher");
        JOB_SITES.put(Blocks.CAULDRON, "minecraft:leatherworker");
        JOB_SITES.put(Blocks.WATER_CAULDRON, "minecraft:leatherworker");
        JOB_SITES.put(Blocks.LAVA_CAULDRON, "minecraft:leatherworker");
        JOB_SITES.put(Blocks.POWDER_SNOW_CAULDRON, "minecraft:leatherworker");
        JOB_SITES.put(Blocks.LECTERN, "minecraft:librarian");
        JOB_SITES.put(Blocks.STONECUTTER, "minecraft:mason");
        JOB_SITES.put(Blocks.LOOM, "minecraft:shepherd");
        JOB_SITES.put(Blocks.SMITHING_TABLE, "minecraft:toolsmith");
        JOB_SITES.put(Blocks.GRINDSTONE, "minecraft:weaponsmith");
        for (Map.Entry<Block, String> e : JOB_SITES.entrySet()) {
            PROFESSION_ICONS.putIfAbsent(e.getValue(), e.getKey().asItem());
        }
        PROFESSION_ICONS.put("minecraft:none", Items.VILLAGER_SPAWN_EGG);
        PROFESSION_ICONS.put("minecraft:nitwit", Items.WHEAT_SEEDS);
        PROFESSION_ICONS.put("wandering_trader", Items.LEAD);
    }

    public static Item iconFor(String professionId) {
        return PROFESSION_ICONS.getOrDefault(professionId, Items.EMERALD);
    }

    public static final class Result {
        public int radius, height;
        public int adults, babies, nitwits, unemployed, zombies, curing, sleeping, knownBed, beds;
        public boolean night;
        public long scannedAtMillis;
        /** profession id -> {job sites, employed villagers} */
        public final Map<String, int[]> professions = new TreeMap<>();

        public int total() { return adults + babies; }

        public int freeSites() {
            int free = 0;
            for (int[] v : professions.values()) free += Math.max(0, v[0] - v[1]);
            return free;
        }
    }

    private static Result last;

    public static Result last() {
        return last;
    }

    public static Result scan(Minecraft mc) {
        if (mc.level == null || mc.player == null) return null;
        Result res = new Result();
        int r = Math.max(8, Math.min(128, Config.get().scanRadius));
        int h = Math.max(4, Math.min(64, Config.get().scanHeight));
        res.radius = r;
        res.height = h;
        BlockPos center = mc.player.blockPosition();

        Map<String, Integer> employed = new TreeMap<>();
        AABB box = new AABB(center).inflate(r, h, r);
        List<Entity> entities = mc.level.getEntities((Entity) null, box, e -> e instanceof Villager || e instanceof ZombieVillager);
        for (Entity e : entities) {
            if (e instanceof ZombieVillager zv) {
                res.zombies++;
                if (zv.isConverting()) res.curing++;
                continue;
            }
            Villager v = (Villager) e;
            if (v.isSleeping()) res.sleeping++;
            if (v.isSleeping() || BedStore.get(v.getStringUUID()) != null) res.knownBed++;
            if (v.isBaby()) { res.babies++; continue; }
            res.adults++;
            String prof = TradeCapture.professionId(v);
            if (prof.equals("minecraft:nitwit")) res.nitwits++;
            else if (prof.equals("minecraft:none")) res.unemployed++;
            else employed.merge(prof, 1, Integer::sum);
        }

        Map<String, Integer> sites = new TreeMap<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                for (int y = -h; y <= h; y++) {
                    p.set(center.getX() + x, center.getY() + y, center.getZ() + z);
                    BlockState st = mc.level.getBlockState(p);
                    if (st.isAir()) continue;
                    Block b = st.getBlock();
                    if (b instanceof BedBlock) {
                        if (st.getValue(BedBlock.PART) == BedPart.HEAD) res.beds++;
                    } else {
                        String prof = JOB_SITES.get(b);
                        if (prof != null) sites.merge(prof, 1, Integer::sum);
                    }
                }
            }
        }
        for (String prof : sites.keySet()) res.professions.put(prof, new int[]{sites.get(prof), 0});
        for (Map.Entry<String, Integer> e : employed.entrySet()) {
            res.professions.computeIfAbsent(e.getKey(), k -> new int[]{0, 0})[1] = e.getValue();
        }
        long dayTime = mc.level.getDayTime() % 24000L;
        res.night = dayTime >= 12500 && dayTime < 23500;
        res.scannedAtMillis = System.currentTimeMillis();
        last = res;
        return res;
    }

    public static void scanAndReport(Minecraft mc) {
        Result res = scan(mc);
        if (res == null) return;
        var player = mc.player;
        player.displayClientMessage(Component.translatable("villagerhelper.scan.header", res.radius, res.height).withStyle(ChatFormatting.GOLD), false);
        player.displayClientMessage(Component.translatable("villagerhelper.scan.villagers",
                res.adults, res.babies, res.nitwits, res.unemployed), false);
        int total = res.total();
        MutableComponent bedLine = Component.translatable("villagerhelper.scan.beds", res.beds, total);
        if (res.beds > total) {
            bedLine.append(" ").append(Component.translatable("villagerhelper.scan.beds.can_breed", res.beds - total).withStyle(ChatFormatting.GREEN));
        } else {
            bedLine.append(" ").append(Component.translatable("villagerhelper.scan.beds.full").withStyle(ChatFormatting.RED));
        }
        player.displayClientMessage(bedLine, false);
        if (res.night) {
            int awake = total - res.sleeping;
            player.displayClientMessage(Component.translatable("villagerhelper.scan.sleep", res.sleeping, awake)
                    .withStyle(awake > 0 ? ChatFormatting.YELLOW : ChatFormatting.GREEN), false);
        }
        player.displayClientMessage(Component.translatable("villagerhelper.scan.knownbeds", res.knownBed, total)
                .withStyle(ChatFormatting.GRAY), false);
        if (res.zombies > 0) {
            player.displayClientMessage(Component.translatable("villagerhelper.scan.zombies", res.zombies, res.curing), false);
        }
        for (Map.Entry<String, int[]> e : res.professions.entrySet()) {
            int s = e.getValue()[0], v = e.getValue()[1];
            ChatFormatting color = s > v ? ChatFormatting.AQUA : (s < v ? ChatFormatting.RED : ChatFormatting.GRAY);
            player.displayClientMessage(Component.literal("  ")
                    .append(professionName(e.getKey()))
                    .append(": ")
                    .append(Component.translatable("villagerhelper.scan.jobsite", s, v).withStyle(color)), false);
        }
        if (res.unemployed > 0 && res.freeSites() == 0) {
            player.displayClientMessage(Component.translatable("villagerhelper.scan.hint.need_sites", res.unemployed).withStyle(ChatFormatting.YELLOW), false);
        }
    }

    public static Component professionName(String prof) {
        String name = prof.startsWith("minecraft:") ? prof.substring(10) : prof;
        return Component.translatable("entity.minecraft.villager." + name);
    }
}
//?}
