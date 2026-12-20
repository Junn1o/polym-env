package com.junnio.search;

//? if >=1.21.11 {
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// Server -> client: the answer to a search request.
// status: see the constants below. waitMs: for COOLDOWN, how long until the next search
// is allowed. scanned: how many containers were looked at.
public record SearchResultPayload(int status, int waitMs, int scanned, boolean truncated, List<SearchHit> hits)
        implements CustomPacketPayload {
    public static final int STATUS_DONE = 0;
    public static final int STATUS_COOLDOWN = 1;
    public static final int STATUS_STARTED = 2;

    public static final Type<SearchResultPayload> TYPE = new Type<>(SearchConstants.id("chest_search_result"));
    public static final StreamCodec<FriendlyByteBuf, SearchResultPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.status());
                buf.writeVarInt(p.waitMs());
                buf.writeVarInt(p.scanned());
                buf.writeBoolean(p.truncated());
                SearchHit.CODEC.apply(ByteBufCodecs.list()).encode(buf, p.hits());
            },
            buf -> new SearchResultPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(),
                    SearchHit.CODEC.apply(ByteBufCodecs.list()).decode(buf))
    );

    public static SearchResultPayload cooldown(long waitMs) {
        return new SearchResultPayload(STATUS_COOLDOWN, (int) waitMs, 0, false, List.of());
    }

    public static SearchResultPayload started() {
        return new SearchResultPayload(STATUS_STARTED, 0, 0, false, List.of());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
//?}
