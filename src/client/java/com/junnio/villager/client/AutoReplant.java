package com.junnio.villager.client;

//? if >=1.21.11 {

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Optional helper: when on, immature crops can't be broken by accident, and after you break a
 * mature crop the matching seed from your hotbar or off hand is planted back, the same as a right click.
 */
public final class AutoReplant {
    private record Pending(BlockPos pos, Item seed, long readyAt, int tries) {}

    private static final Deque<Pending> queue = new ArrayDeque<>();

    private AutoReplant() {}

    public static boolean enabled() {
        return Config.get().autoReplant;
    }

    /** Is this a crop we handle? */
    public static boolean isCrop(BlockState state) {
        Block b = state.getBlock();
        return b instanceof CropBlock || b == Blocks.NETHER_WART;
    }

    public static boolean isMature(BlockState state) {
        Block b = state.getBlock();
        if (b instanceof CropBlock crop) return crop.isMaxAge(state);
        if (b == Blocks.NETHER_WART) return state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
        return true;
    }

    /** Called before a block is attacked: block breaking young crops while enabled. */
    public static boolean shouldBlockAttack(Level level, BlockPos pos) {
        if (!enabled()) return false;
        BlockState st = level.getBlockState(pos);
        return isCrop(st) && !isMature(st);
    }

    /** Called after the client broke a block. */
    public static void onBroken(Level level, BlockPos pos, BlockState state) {
        if (!enabled() || !isCrop(state) || !isMature(state)) return;
        Item seed = state.getBlock().asItem(); // wheat -> wheat seeds, carrots -> carrot, ...
        queue.add(new Pending(pos.immutable(), seed, level.getGameTime() + 1, 0));
    }

    public static void tick(Minecraft mc) {
        if (queue.isEmpty()) return;
        if (mc.level == null || mc.player == null || mc.gameMode == null || !enabled()) {
            queue.clear();
            return;
        }
        long now = mc.level.getGameTime();
        int n = queue.size();
        for (int i = 0; i < n; i++) {
            Pending p = queue.poll();
            if (p == null) break;
            if (now < p.readyAt()) {
                queue.add(p);
                continue;
            }
            if (!tryPlant(mc, p) && p.tries() < 10) {
                queue.add(new Pending(p.pos(), p.seed(), now + 2, p.tries() + 1));
            }
        }
    }

    /** @return true when done (planted, or no longer possible). */
    private static boolean tryPlant(Minecraft mc, Pending p) {
        var player = mc.player;
        if (!mc.level.getBlockState(p.pos()).isAir()) return true; // already replanted or something else there
        BlockPos below = p.pos().below();
        BlockState soil = mc.level.getBlockState(below);
        boolean okSoil = p.seed() == net.minecraft.world.item.Items.NETHER_WART
                ? soil.is(Blocks.SOUL_SAND) : soil.is(Blocks.FARMLAND);
        if (!okSoil) return false; // farmland may still be syncing
        if (player.position().distanceTo(Vec3.atCenterOf(p.pos())) > 5.0) return true;

        Inventory inv = player.getInventory();
        InteractionHand hand;
        int oldSlot = inv.getSelectedSlot();
        int slot = -1;
        if (player.getOffhandItem().is(p.seed())) {
            hand = InteractionHand.OFF_HAND;
        } else {
            for (int i = 0; i < 9; i++) {
                ItemStack s = inv.getItem(i);
                if (s.is(p.seed())) { slot = i; break; }
            }
            if (slot < 0) return true; // no seed in hotbar: nothing to do
            hand = InteractionHand.MAIN_HAND;
            inv.setSelectedSlot(slot);
        }
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(below).add(0, 0.5, 0), Direction.UP, below, false);
        mc.gameMode.useItemOn(player, hand, hit);
        if (slot >= 0) inv.setSelectedSlot(oldSlot);
        return true;
    }
}
//?}
