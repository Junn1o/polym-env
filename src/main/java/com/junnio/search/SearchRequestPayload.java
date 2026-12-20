package com.junnio.search;

//? if >=1.21.11 {
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;

import java.util.List;

// Client -> server: find containers near me that hold any of these items.
public record SearchRequestPayload(List<Item> items) implements CustomPacketPayload {
    public static final Type<SearchRequestPayload> TYPE = new Type<>(SearchConstants.id("chest_search_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SearchRequestPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.registry(Registries.ITEM).apply(ByteBufCodecs.list(SearchConstants.MAX_ITEMS_PER_QUERY)),
            SearchRequestPayload::items,
            SearchRequestPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
//?}
