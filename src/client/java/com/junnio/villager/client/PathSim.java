package com.junnio.villager.client;

//? if >=1.21.11 {

import com.junnio.villager.client.data.BedStore;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Runs the game's own path finder on the client, the same way a villager checks a bed before breeding
 * (VillagerMakeLove: navigation.createPath(bed, 1), follow range 48, 768 visited nodes, doors allowed),
 * and draws the result with particles.
 */
public final class PathSim {
    /** Villager follow range (attribute default) and POI search radius used by breeding. */
    private static final int RANGE = 48;
    private static final int MAX_BEDS = 24;

    public record Result(BlockPos bed, Path path, boolean reachable, String owner) {}

    private record Viz(List<Vec3> points, BlockPos bed, boolean ok, long until) {}

    private static final List<Viz> visuals = new ArrayList<>();

    private PathSim() {}

    /** Find a path from the villager to a bed head, like the server would. */
    public static Path pathTo(Villager v, BlockPos bed) {
        Minecraft mc = Minecraft.getInstance();
        WalkNodeEvaluator eval = new WalkNodeEvaluator();
        eval.setCanPassDoors(true);
        eval.setCanOpenDoors(true);
        eval.setCanFloat(true);
        PathFinder finder = new PathFinder(eval, RANGE * 16);
        BlockPos from = v.blockPosition();
        int k = RANGE + 8;
        PathNavigationRegion region = new PathNavigationRegion(mc.level, from.offset(-k, -k, -k), from.offset(k, k, k));
        try {
            return finder.findPath(region, v, Set.of(bed), RANGE, 1, 1.0f);
        } catch (Exception e) {
            VillagerClient.LOG.warn("Path simulation failed", e);
            return null;
        }
    }

    /** All bed heads within the breeding search radius of the villager. */
    public static List<BlockPos> bedsNear(Villager v) {
        Minecraft mc = Minecraft.getInstance();
        List<BlockPos> beds = new ArrayList<>();
        BlockPos c = v.blockPosition();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int h = Math.min(RANGE, 24);
        for (int x = -RANGE; x <= RANGE; x++) {
            for (int z = -RANGE; z <= RANGE; z++) {
                if (x * x + z * z > RANGE * RANGE) continue;
                for (int y = -h; y <= h; y++) {
                    p.set(c.getX() + x, c.getY() + y, c.getZ() + z);
                    BlockState st = mc.level.getBlockState(p);
                    if (st.getBlock() instanceof BedBlock && st.getValue(BedBlock.PART) == BedPart.HEAD) {
                        beds.add(p.immutable());
                    }
                }
            }
        }
        beds.sort((a, b) -> Double.compare(a.distSqr(c), b.distSqr(c)));
        return beds;
    }

    /** Which villager (other than `self`) is known to use this bed, if any. */
    private static String ownerOf(BlockPos bed, Villager self) {
        Minecraft mc = Minecraft.getInstance();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Villager other && other != self && other.isSleeping()
                    && other.getSleepingPos().map(bed::equals).orElse(false)) {
                return other.getStringUUID();
            }
            if (e instanceof Villager other && other != self) {
                BedStore.Bed b = BedStore.get(other.getStringUUID());
                if (b != null && b.x == bed.getX() && b.y == bed.getY() && b.z == bed.getZ()) return other.getStringUUID();
            }
        }
        return null;
    }

    public static Villager findLoaded(String uuid) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Villager v && v.getStringUUID().equals(uuid)) return v;
        }
        return null;
    }

    /** Simulate for the villager under the crosshair and report in chat. */
    public static void checkLookedAt(Minecraft mc) {
        if (mc.player == null) return;
        if (mc.crosshairPickEntity instanceof Villager v) {
            check(mc, v);
        } else {
            mc.player.displayClientMessage(Component.translatable("villagerhelper.cmd.look_at_villager").withStyle(ChatFormatting.RED), false);
        }
    }

    public static void check(Minecraft mc, Villager v) {
        if (mc.level == null || mc.player == null) return;
        var player = mc.player;
        player.displayClientMessage(Component.translatable("villagerhelper.path.header",
                TradeCapture.professionName(v), v.getBlockX(), v.getBlockY(), v.getBlockZ()).withStyle(ChatFormatting.GOLD), false);
        if (v.isBaby()) {
            player.displayClientMessage(Component.translatable("villagerhelper.path.baby").withStyle(ChatFormatting.YELLOW), false);
        }

        // 1) Its own bed, if we know it
        BedStore.Bed own = BedStore.get(v.getStringUUID());
        BlockPos ownPos = v.isSleeping() ? v.getSleepingPos().orElse(null)
                : own != null ? new BlockPos(own.x, own.y, own.z) : null;
        if (ownPos != null) {
            Path p = pathTo(v, ownPos);
            boolean ok = p != null && p.canReach();
            show(p, ownPos, ok);
            player.displayClientMessage(Component.translatable(ok ? "villagerhelper.path.own_ok" : "villagerhelper.path.own_bad",
                    ownPos.getX(), ownPos.getY(), ownPos.getZ()).withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED), false);
        } else {
            player.displayClientMessage(Component.translatable("villagerhelper.path.own_unknown").withStyle(ChatFormatting.GRAY), false);
        }

        // 2) Free beds the villager could claim for a baby
        List<BlockPos> beds = bedsNear(v);
        int free = 0, reachableFree = 0, taken = 0;
        BlockPos bestOk = null, firstBad = null;
        Path bestOkPath = null, firstBadPath = null;
        Set<BlockPos> checked = new HashSet<>();
        for (BlockPos bed : beds) {
            if (bed.equals(ownPos)) continue;
            if (ownerOf(bed, v) != null) { taken++; continue; }
            free++;
            if (checked.size() >= MAX_BEDS) continue;
            checked.add(bed);
            Path p = pathTo(v, bed);
            if (p != null && p.canReach()) {
                reachableFree++;
                if (bestOk == null) { bestOk = bed; bestOkPath = p; }
            } else if (firstBad == null) {
                firstBad = bed;
                firstBadPath = p;
            }
        }
        if (bestOk != null) show(bestOkPath, bestOk, true);
        if (firstBad != null) show(firstBadPath, firstBad, false);

        player.displayClientMessage(Component.translatable("villagerhelper.path.beds", beds.size(), taken, free, reachableFree,
                checked.size()).withStyle(ChatFormatting.WHITE), false);
        if (firstBad != null) {
            player.displayClientMessage(Component.translatable("villagerhelper.path.bad_bed",
                    firstBad.getX(), firstBad.getY(), firstBad.getZ()).withStyle(ChatFormatting.RED), false);
        }

        // 3) Verdict
        String verdict;
        ChatFormatting color;
        if (v.isBaby()) {
            verdict = "villagerhelper.path.verdict.baby";
            color = ChatFormatting.YELLOW;
        } else if (reachableFree > 0) {
            verdict = "villagerhelper.path.verdict.food";
            color = ChatFormatting.GREEN;
        } else if (free > 0) {
            verdict = "villagerhelper.path.verdict.path";
            color = ChatFormatting.RED;
        } else {
            verdict = "villagerhelper.path.verdict.nobed";
            color = ChatFormatting.RED;
        }
        player.displayClientMessage(Component.translatable(verdict).withStyle(color), false);
        // With the server part installed, follow up with exact food and bed data.
        ServerLink.verdictFor(v);
    }

    private static void show(Path path, BlockPos bed, boolean ok) {
        List<Vec3> pts = new ArrayList<>();
        if (path != null) {
            for (int i = 0; i < path.getNodeCount(); i++) {
                Node n = path.getNode(i);
                pts.add(new Vec3(n.x + 0.5, n.y + 0.3, n.z + 0.5));
            }
        }
        Minecraft mc = Minecraft.getInstance();
        long until = mc.level == null ? 0 : mc.level.getGameTime() + 20 * 15;
        visuals.add(new Viz(pts, bed, ok, until));
    }

    private static final ParticleOptions RED = new DustParticleOptions(0xFF3030, 1.2f);
    private static final ParticleOptions GREEN = new DustParticleOptions(0x40FF60, 1.2f);

    public static void clearVisuals() {
        visuals.clear();
    }

    public static void tick(Minecraft mc) {
        if (visuals.isEmpty() || mc.level == null) {
            if (mc.level == null) visuals.clear();
            return;
        }
        long now = mc.level.getGameTime();
        visuals.removeIf(v -> v.until() < now);
        if (now % 5 != 0) return;
        for (Viz v : visuals) {
            ParticleOptions dust = v.ok() ? GREEN : RED;
            for (Vec3 p : v.points()) {
                mc.level.addAlwaysVisibleParticle(dust, p.x, p.y, p.z, 0, 0, 0);
            }
            // mark the end of a failed path (where the villager gets stuck)
            if (!v.ok() && !v.points().isEmpty()) {
                Vec3 end = v.points().get(v.points().size() - 1);
                mc.level.addAlwaysVisibleParticle(ParticleTypes.ANGRY_VILLAGER, end.x, end.y + 0.8, end.z, 0, 0, 0);
            }
            mc.level.addAlwaysVisibleParticle(v.ok() ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ANGRY_VILLAGER,
                    v.bed().getX() + 0.5, v.bed().getY() + 0.9, v.bed().getZ() + 0.5, 0, 0, 0);
        }
    }
}
//?}
