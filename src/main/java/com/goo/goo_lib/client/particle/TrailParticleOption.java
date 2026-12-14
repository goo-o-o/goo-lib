package com.goo.goo_lib.client.particle;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

public record TrailParticleOption(
        ParticleType<?> particleType,
        Integer entityId,
        Float minVertexDistance,
        Float width,
        boolean smoothInterpolation,
        boolean bloom,
        float bloomIntensity
) implements ParticleOptions {
    public TrailParticleOption {
        if (minVertexDistance == null) minVertexDistance = 0.1F;
        if (width == null) width = 0.15F;
        if (bloom && bloomIntensity <= 0.0F) bloomIntensity = 0.35F;
        bloomIntensity = Math.clamp(bloomIntensity, 0.0F, 1.0F);
    }

    public TrailParticleOption(
            ParticleType<?> particleType,
            Integer entityId,
            Float minVertexDistance,
            Float width,
            boolean smoothInterpolation,
            boolean bloom
    ) {
        this(particleType, entityId, minVertexDistance, width, smoothInterpolation, bloom, bloom ? 0.35F : 0.0F);
    }

    public static MapCodec<TrailParticleOption> codec() {
        return RecordCodecBuilder.mapCodec(instance -> instance.group(
                BuiltInRegistries.PARTICLE_TYPE.byNameCodec().fieldOf("particleType").forGetter(TrailParticleOption::particleType),
                Codec.INT.optionalFieldOf("entityId").forGetter(options -> Optional.ofNullable(options.entityId())),
                Codec.FLOAT.optionalFieldOf("minVertexDistance", 0.1F).forGetter(TrailParticleOption::minVertexDistance),
                Codec.FLOAT.optionalFieldOf("width", 0.15F).forGetter(TrailParticleOption::width),
                Codec.BOOL.optionalFieldOf("smoothInterpolation", true).forGetter(TrailParticleOption::smoothInterpolation),
                Codec.BOOL.optionalFieldOf("bloom", false).forGetter(TrailParticleOption::bloom),
                Codec.FLOAT.optionalFieldOf("bloomIntensity", 0.35F).forGetter(TrailParticleOption::bloomIntensity)
        ).apply(instance, (type, entityIdOpt, minVertexDistance, width, smooth, bloom, bloomIntensity) ->
                new TrailParticleOption(type, entityIdOpt.orElse(null), minVertexDistance, width, smooth, bloom, bloom ? bloomIntensity : 0.0F)));
    }

    public static StreamCodec<RegistryFriendlyByteBuf, TrailParticleOption> streamCodec() {
        return StreamCodec.of(
                (buf, opt) -> {
                    ByteBufCodecs.registry(Registries.PARTICLE_TYPE).encode(buf, opt.particleType());
                    ByteBufCodecs.optional(ByteBufCodecs.VAR_INT).encode(buf, Optional.ofNullable(opt.entityId()));
                    buf.writeFloat(opt.minVertexDistance());
                    buf.writeFloat(opt.width());
                    buf.writeBoolean(opt.smoothInterpolation());
                    buf.writeBoolean(opt.bloom());
                    buf.writeFloat(opt.bloomIntensity());
                },
                buf -> new TrailParticleOption(
                        ByteBufCodecs.registry(Registries.PARTICLE_TYPE).decode(buf),
                        ByteBufCodecs.optional(ByteBufCodecs.VAR_INT).decode(buf).orElse(null),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readBoolean(),
                        buf.readBoolean(),
                        buf.readFloat()
                )
        );
    }

    @Override
    public @NotNull ParticleType<?> getType() {
        return this.particleType;
    }
}