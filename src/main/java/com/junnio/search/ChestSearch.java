package com.junnio.search;

//? if >=1.21.11 {
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Server side of the chest search: takes requests, enforces the cooldown and runs
// the searches a little every tick.
public final class ChestSearch {
    private static final Map<UUID, Long> lastSearch = new HashMap<>();
    private static final Map<UUID, Running> running = new LinkedHashMap<>();

    public static void init() {
        PayloadTypeRegistry.playC2S().register(SearchRequestPayload.TYPE, SearchRequestPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SearchResultPayload.TYPE, SearchResultPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SearchRequestPayload.TYPE,
                (payload, context) -> onRequest(context.player(), payload.items()));
        ServerTickEvents.END_SERVER_TICK.register(ChestSearch::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            lastSearch.remove(handler.getPlayer().getUUID());
            running.remove(handler.getPlayer().getUUID());
        });
    }

    private static void onRequest(ServerPlayer player, List<Item> requested) {
        Set<Item> items = new LinkedHashSet<>(requested);
        items.remove(Items.AIR);
        if (items.isEmpty()) {
            return;
        }
        UUID id = player.getUUID();
        long now = System.currentTimeMillis();
        Long last = lastSearch.get(id);
        if (last != null && now - last < SearchConstants.COOLDOWN_MS) {
            ServerPlayNetworking.send(player, SearchResultPayload.cooldown(SearchConstants.COOLDOWN_MS - (now - last)));
            return;
        }
        lastSearch.put(id, now);
        // a new search replaces one that is still running
        int viewDistance = player.level().getServer().getPlayerList().getViewDistance();
        int chunkRadius = viewDistance > 0 ? viewDistance : SearchConstants.DEFAULT_CHUNK_RADIUS;
        running.put(id, new Running(player, new SearchJob(player.level(), player.blockPosition(), chunkRadius, items)));
        ServerPlayNetworking.send(player, SearchResultPayload.started());
    }

    private static void tick(MinecraftServer server) {
        if (running.isEmpty()) {
            return;
        }
        long deadline = System.nanoTime() + SearchConstants.TICK_BUDGET_NANOS;
        Iterator<Running> it = running.values().iterator();
        while (it.hasNext() && System.nanoTime() < deadline) {
            Running r = it.next();
            ServerPlayer player = r.player;
            if (player.isRemoved() || player.hasDisconnected() || player.level() != r.job.level()) {
                it.remove();
                continue;
            }
            // share the budget: each search gets a slice, the last one whatever is left
            long slice = Math.max(200_000L, (deadline - System.nanoTime()) / Math.max(1, running.size()));
            if (r.job.step(Math.min(deadline, System.nanoTime() + slice))) {
                it.remove();
                List<SearchHit> hits = r.job.hits();
                boolean truncated = hits.size() > SearchConstants.MAX_HITS;
                if (truncated) {
                    hits = hits.subList(0, SearchConstants.MAX_HITS);
                }
                ServerPlayNetworking.send(player, new SearchResultPayload(
                        SearchResultPayload.STATUS_DONE, 0, r.job.scanned(), truncated, List.copyOf(hits)));
            }
        }
    }

    private record Running(ServerPlayer player, SearchJob job) {
    }

    private ChestSearch() {
    }
}
//?}
