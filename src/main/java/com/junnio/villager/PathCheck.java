package com.junnio.villager;

//? if >=1.21.11 {
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

import java.util.Set;

/**
 * The same path search a villager does before it claims a bed for breeding
 * (VillagerMakeLove: navigation.createPath(bed, 1); follow range 48; 768 nodes; doors allowed),
 * but without touching the villager's own navigation.
 */
public final class PathCheck {
    public static final int RANGE = 48;

    private PathCheck() {}

    public static Path pathTo(Level level, Mob mob, BlockPos target, int reach) {
        WalkNodeEvaluator eval = new WalkNodeEvaluator();
        eval.setCanPassDoors(true);
        eval.setCanOpenDoors(true);
        eval.setCanFloat(true);
        PathFinder finder = new PathFinder(eval, RANGE * 16);
        BlockPos from = mob.blockPosition();
        int k = RANGE + 8;
        PathNavigationRegion region = new PathNavigationRegion(level, from.offset(-k, -k, -k), from.offset(k, k, k));
        try {
            return finder.findPath(region, mob, Set.of(target), RANGE, reach, 1.0f);
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean canReach(Level level, Mob mob, BlockPos target, int reach) {
        Path p = pathTo(level, mob, target, reach);
        return p != null && p.canReach();
    }
}
//?}
