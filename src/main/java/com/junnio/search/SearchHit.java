package com.junnio.search;

//? if >=1.21.11 {
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;

// One container that holds the searched item. For a double chest, pos is one half
// and other is the second half; count covers both halves.
// count: items lying directly in the container; nested: items inside shulker boxes
// or bundles stored in the container.
public record SearchHit(BlockPos pos, Optional<BlockPos> other, int count, int nested) {
    public static final StreamCodec<FriendlyByteBuf, SearchHit> CODEC = StreamCodec.of(
            (buf, hit) -> {
                buf.writeBlockPos(hit.pos());
                buf.writeOptional(hit.other(), (b, p) -> b.writeBlockPos(p));
                buf.writeVarInt(hit.count());
                buf.writeVarInt(hit.nested());
            },
            buf -> new SearchHit(buf.readBlockPos(), buf.readOptional(b -> b.readBlockPos()), buf.readVarInt(), buf.readVarInt())
    );

    public int total() {
        return count + nested;
    }
}
//?}
