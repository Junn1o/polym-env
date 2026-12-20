package com.junnio.search;

//? if >=1.21.11 {
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// One search, split into small steps so a big base never stalls a server tick.
// Only chunks that are already loaded are read; nothing is loaded or generated.
public final class SearchJob {
    private final ServerLevel level;
    private final BlockPos center;
    private final int radius;
    private final Set<Item> items;

    private final ArrayDeque<ChunkPos> chunks = new ArrayDeque<>();
    private final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
    private ChunkPos currentChunk;
    private final Map<Long, Found> found = new LinkedHashMap<>();
    private int scanned;

    public SearchJob(ServerLevel level, BlockPos center, int radius, Set<Item> items) {
        this.level = level;
        this.center = center.immutable();
        this.radius = radius;
        this.items = Set.copyOf(items);

        int minX = SectionPos.blockToSectionCoord(center.getX() - radius);
        int maxX = SectionPos.blockToSectionCoord(center.getX() + radius);
        int minZ = SectionPos.blockToSectionCoord(center.getZ() - radius);
        int maxZ = SectionPos.blockToSectionCoord(center.getZ() + radius);
        List<ChunkPos> all = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                all.add(new ChunkPos(x, z));
            }
        }
        ChunkPos mid = new ChunkPos(center);
        all.sort(Comparator.comparingInt(c -> c.distanceSquared(mid)));
        chunks.addAll(all);
    }

    public ServerLevel level() {
        return level;
    }

    // Works until the deadline (System.nanoTime) and returns true once the search is done.
    public boolean step(long deadlineNanos) {
        int sinceCheck = 0;
        while (true) {
            if (pending.isEmpty()) {
                if (chunks.isEmpty()) {
                    return true;
                }
                queueChunk(chunks.poll());
            } else {
                scan(pending.poll());
            }
            if (++sinceCheck >= 16) {
                sinceCheck = 0;
                if (System.nanoTime() >= deadlineNanos) {
                    return chunks.isEmpty() && pending.isEmpty();
                }
            }
        }
    }

    private void queueChunk(ChunkPos pos) {
        currentChunk = pos;
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
        if (chunk == null) {
            return;
        }
        for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
            BlockPos p = entry.getKey();
            if (entry.getValue() instanceof Container && inRange(p)) {
                pending.add(p);
            }
        }
    }

    private boolean inRange(BlockPos p) {
        return Math.abs(p.getX() - center.getX()) <= radius
                && Math.abs(p.getY() - center.getY()) <= radius
                && Math.abs(p.getZ() - center.getZ()) <= radius;
    }

    private void scan(BlockPos pos) {
        // the chunk may have unloaded or changed since it was queued
        LevelChunk chunk = level.getChunkSource().getChunkNow(currentChunk.x, currentChunk.z);
        if (chunk == null) {
            pending.clear();
            return;
        }
        BlockEntity be = chunk.getBlockEntities().get(pos);
        if (!(be instanceof Container container)) {
            return;
        }
        // an unopened loot chest has no items yet; reading it would roll the loot
        if (be instanceof RandomizableContainer loot && loot.getLootTable() != null) {
            return;
        }
        scanned++;

        int direct = 0;
        int nested = 0;
        int size = container.getContainerSize();
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (items.contains(stack.getItem())) {
                direct += stack.getCount();
            }
            nested += countNested(stack);
        }
        if (direct + nested == 0) {
            return;
        }

        BlockPos other = otherChestHalf(pos, be.getBlockState());
        BlockPos key = other != null && other.asLong() < pos.asLong() ? other : pos;
        Found f = found.computeIfAbsent(key.asLong(), k -> new Found(key, other == null ? null : (key == pos ? other : pos)));
        f.count += direct;
        f.nested += nested;
    }

    private int countNested(ItemStack stack) {
        int n = 0;
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents != null) {
            for (ItemStack inner : contents.nonEmptyItems()) {
                if (items.contains(inner.getItem())) {
                    n += inner.getCount();
                }
            }
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            for (ItemStack inner : bundle.items()) {
                if (items.contains(inner.getItem())) {
                    n += inner.getCount();
                }
            }
        }
        return n;
    }

    private static BlockPos otherChestHalf(BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof ChestBlock) || !state.hasProperty(ChestBlock.TYPE)
                || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return null;
        }
        return pos.relative(ChestBlock.getConnectedDirection(state));
    }

    public int scanned() {
        return scanned;
    }

    // Hits sorted nearest first.
    public List<SearchHit> hits() {
        List<SearchHit> out = new ArrayList<>(found.size());
        for (Found f : found.values()) {
            out.add(new SearchHit(f.pos, Optional.ofNullable(f.other), f.count, f.nested));
        }
        out.sort(Comparator.comparingDouble(h -> h.pos().distSqr(center)));
        return out;
    }

    private static final class Found {
        final BlockPos pos;
        final BlockPos other;
        int count;
        int nested;

        Found(BlockPos pos, BlockPos other) {
            this.pos = pos;
            this.other = other;
        }
    }
}
//?}
