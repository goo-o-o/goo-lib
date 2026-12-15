package com.goo.goo_lib.common.physics.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Water buoyancy and fluid drag configuration for a rigid body.
 */
public record BuoyancyConfig(
        boolean enabled,
        float buoyancyFactor,
        float linearDrag,
        float angularDrag
) {
    public static final BuoyancyConfig DEFAULT = new BuoyancyConfig(true, 1.15f, 0.5f, 0.3f);
    public static final BuoyancyConfig DISABLED = new BuoyancyConfig(false, 0.0f, 0.0f, 0.0f);

    public static final Codec<BuoyancyConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(BuoyancyConfig::enabled),
            Codec.FLOAT.optionalFieldOf("buoyancy_factor", 1.15f).forGetter(BuoyancyConfig::buoyancyFactor),
            Codec.FLOAT.optionalFieldOf("linear_drag", 0.5f).forGetter(BuoyancyConfig::linearDrag),
            Codec.FLOAT.optionalFieldOf("angular_drag", 0.3f).forGetter(BuoyancyConfig::angularDrag)
    ).apply(instance, BuoyancyConfig::new));
}
