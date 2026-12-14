package com.goo.goo_lib.util.lightning;

import lombok.Getter;

/**
 * Built-in visual presets for lightning and static arc effects.
 */
@Getter
public enum LightningStyle {
    ELECTRIC_BLUE(0xFFFFFF, 0x38D6FF, 0.085F, 0.35F, 0, 0.35F, 0.75F),
    VOID_PURPLE(0xF5D0FF, 0x8A2BE2, 0.095F, 0.32F, 1, 0.30F, 0.80F),
    SOLAR_GOLD(0xFFFDE0, 0xFFB020, 0.100F, 0.25F, 1, 0.25F, 0.85F),
    CRIMSON_RED(0xFFE0E0, 0xFF2A44, 0.095F, 0.40F, 0, 0.40F, 0.80F),
    EMERALD_ARC(0xE8FFF0, 0x22FF77, 0.080F, 0.30F, 1, 0.28F, 0.70F),
    STATIC_SPARK(0xFFFFFF, 0x7CE8FF, 0.045F, 0.45F, 0, 0.20F, 0.55F);

    private final int coreColor;
    private final int outerColor;
    private final float thickness;
    private final float jaggedness;
    private final int smoothingIterations;
    private final float branchChance;
    private final float bloomIntensity;

    LightningStyle(
            int coreColor,
            int outerColor,
            float thickness,
            float jaggedness,
            int smoothingIterations,
            float branchChance,
            float bloomIntensity
    ) {
        this.coreColor = coreColor;
        this.outerColor = outerColor;
        this.thickness = thickness;
        this.jaggedness = jaggedness;
        this.smoothingIterations = smoothingIterations;
        this.branchChance = branchChance;
        this.bloomIntensity = bloomIntensity;
    }
}
