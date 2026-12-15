package com.goo.goo_lib.common.physics.api;

import com.github.stephengold.joltjni.enumerate.EMotionType;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Motion behavior of a rigid body.
 */
public enum MotionType {
    STATIC(EMotionType.Static),
    KINEMATIC(EMotionType.Kinematic),
    DYNAMIC(EMotionType.Dynamic);

    public static final Codec<MotionType> CODEC = Codec.STRING.xmap(
            name -> MotionType.valueOf(name.toUpperCase()),
            type -> type.name().toLowerCase()
    );

    public static final StreamCodec<ByteBuf, MotionType> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            idx -> values()[idx],
            Enum::ordinal
    );

    private final EMotionType joltType;

    MotionType(EMotionType joltType) {
        this.joltType = joltType;
    }

    public EMotionType toJolt() {
        return joltType;
    }
}
