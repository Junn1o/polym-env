package com.junnio.search;

//? if >=1.21.11 {
import com.junnio.Polymenv;
import net.minecraft.resources.Identifier;

// Shared settings for the chest search feature.
public final class SearchConstants {
    // Chunks searched around the player when the server's view distance is unknown.
    // Normally the search covers the server's view distance (what players have loaded).
    public static final int DEFAULT_CHUNK_RADIUS = 10;
    // A player may start one search every this many milliseconds.
    public static final long COOLDOWN_MS = 5000L;
    // Server time spent on searches per tick, across all players. Big searches
    // take more ticks instead of more time per tick.
    public static final long TICK_BUDGET_NANOS = 1_000_000L;
    // At most this many item types per search (one text query can match many items).
    public static final int MAX_ITEMS_PER_QUERY = 256;
    // Keeps the result packet well under the 1 MiB custom payload limit.
    public static final int MAX_HITS = 20_000;

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Polymenv.MOD_ID, path);
    }

    private SearchConstants() {
    }
}
//?}
