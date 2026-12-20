package com.junnio.search.client;

//? if >=1.21.11 {
import com.junnio.search.SearchConstants;
import com.junnio.search.SearchHit;
import com.junnio.search.SearchRequestPayload;
import com.junnio.search.SearchResultPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import java.util.List;

// Client side of the chest search: sends requests, keeps the last result and
// the highlights, and adds the search button to the inventory.
public final class ChestSearchClient {
    public static final long HIGHLIGHT_MS = 30_000L;

    public enum State { IDLE, SEARCHING, DONE, COOLDOWN, NOT_ON_SERVER }

    public static State state = State.IDLE;
    public static List<Item> query = List.of();
    public static List<SearchHit> hits = List.of();
    public static int scanned;
    public static boolean truncated;
    // System.currentTimeMillis() until which a new search would be refused
    public static long cooldownUntil;
    // System.currentTimeMillis() until which the hits are highlighted in the world
    public static long highlightUntil;
    public static ResourceKey<Level> highlightLevel;
    // a search with no answer after this long is treated as lost (for example the
    // server dropped it because the player changed dimension)
    private static final long SEARCH_TIMEOUT_MS = 30_000L;
    private static long searchStarted;

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(SearchResultPayload.TYPE, (payload, context) -> onResult(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof InventoryScreen inventory) {
                SearchButton button = new SearchButton(inventory);
                Screens.getButtons(screen).add(button);
                // the recipe book moves the inventory sideways, so follow it
                ScreenEvents.afterTick(screen).register(s -> button.follow());
            }
        });
        HighlightRenderer.init();
    }

    public static boolean canSearch() {
        long now = System.currentTimeMillis();
        if (state == State.SEARCHING && now - searchStarted > SEARCH_TIMEOUT_MS) {
            state = State.IDLE;
        }
        return now >= cooldownUntil && state != State.SEARCHING;
    }

    public static void search(List<Item> items) {
        if (items.isEmpty()) {
            return;
        }
        if (!ClientPlayNetworking.canSend(SearchRequestPayload.TYPE)) {
            state = State.NOT_ON_SERVER;
            return;
        }
        if (items.size() > SearchConstants.MAX_ITEMS_PER_QUERY) {
            items = items.subList(0, SearchConstants.MAX_ITEMS_PER_QUERY);
        }
        query = List.copyOf(items);
        state = State.SEARCHING;
        searchStarted = System.currentTimeMillis();
        cooldownUntil = System.currentTimeMillis() + SearchConstants.COOLDOWN_MS;
        ClientPlayNetworking.send(new SearchRequestPayload(query));
    }

    private static void onResult(SearchResultPayload payload) {
        long now = System.currentTimeMillis();
        switch (payload.status()) {
            case SearchResultPayload.STATUS_STARTED -> state = State.SEARCHING;
            case SearchResultPayload.STATUS_COOLDOWN -> {
                state = State.COOLDOWN;
                cooldownUntil = now + payload.waitMs();
            }
            default -> {
                state = State.DONE;
                hits = payload.hits();
                scanned = payload.scanned();
                truncated = payload.truncated();
                Minecraft mc = Minecraft.getInstance();
                highlightLevel = mc.level == null ? null : mc.level.dimension();
                highlightUntil = hits.isEmpty() ? 0 : now + HIGHLIGHT_MS;
                if (mc.player != null && !(mc.screen instanceof ChestSearchScreen)) {
                    mc.player.displayClientMessage(summary(), true);
                }
            }
        }
    }

    public static Component summary() {
        Component name = query.size() == 1 ? query.get(0).getName() : Component.empty();
        if (hits.isEmpty()) {
            return query.size() == 1
                    ? Component.translatable("polym-env.search.none_named", name)
                    : Component.translatable("polym-env.search.none");
        }
        return query.size() == 1
                ? Component.translatable("polym-env.search.found_named", hits.size(), name)
                : Component.translatable("polym-env.search.found", hits.size());
    }

    public static void clearHighlights() {
        highlightUntil = 0;
    }

    private static void clear() {
        state = State.IDLE;
        query = List.of();
        hits = List.of();
        scanned = 0;
        truncated = false;
        cooldownUntil = 0;
        highlightUntil = 0;
        highlightLevel = null;
    }

    private ChestSearchClient() {
    }
}
//?}
