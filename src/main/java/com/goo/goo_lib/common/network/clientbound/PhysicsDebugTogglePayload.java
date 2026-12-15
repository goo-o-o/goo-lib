package com.goo.goo_lib.common.network.clientbound;

import com.goo.goo_lib.common.GooLib;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Toggles the client-side {@code PhysicsDebugRenderer}.
 */
public record PhysicsDebugTogglePayload(boolean enabled) implements CustomPacketPayload {
    public static final Type<PhysicsDebugTogglePayload> TYPE = new Type<>(GooLib.loc("physics_debug_toggle"));

    public static final StreamCodec<FriendlyByteBuf, PhysicsDebugTogglePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PhysicsDebugTogglePayload::enabled,
            PhysicsDebugTogglePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
