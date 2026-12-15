package com.goo.goo_lib.common.network.clientbound;

import com.goo.goo_lib.common.GooLib;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Removes physics bodies from clients.
 */
public record PhysicsBodyDespawnPayload(int[] bodyIds) implements CustomPacketPayload {
    public static final Type<PhysicsBodyDespawnPayload> TYPE = new Type<>(GooLib.loc("physics_body_despawn"));

    public static final StreamCodec<FriendlyByteBuf, PhysicsBodyDespawnPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeVarIntArray(payload.bodyIds),
            buf -> new PhysicsBodyDespawnPayload(buf.readVarIntArray())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
