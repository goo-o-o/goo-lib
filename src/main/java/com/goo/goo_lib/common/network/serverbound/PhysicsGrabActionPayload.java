package com.goo.goo_lib.common.network.serverbound;

import com.goo.goo_lib.common.GooLib;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Sent by the client when empty-hand right/left clicking to grab, drop, or throw a physics body.
 */
public record PhysicsGrabActionPayload(Action action) implements CustomPacketPayload {
    public static final Type<PhysicsGrabActionPayload> TYPE = new Type<>(GooLib.loc("physics_grab_action"));

    public enum Action {
        TOGGLE_GRAB,
        THROW,
        PUNCH
    }

    public static final StreamCodec<FriendlyByteBuf, PhysicsGrabActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(i -> Action.values()[i], Enum::ordinal),
            PhysicsGrabActionPayload::action,
            PhysicsGrabActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
