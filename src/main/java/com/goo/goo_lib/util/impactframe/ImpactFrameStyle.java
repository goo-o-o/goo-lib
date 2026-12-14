package com.goo.goo_lib.util.impactframe;

import lombok.Getter;

import java.util.Locale;

@Getter
public enum ImpactFrameStyle {
    CLASSIC_CLASH(0),
    INK_SPLASH(1),
    POWER_SHOCKWAVE(2),
    ACTION_BEAT(3),
    CLASSIC_BW(4),
    INVERTED(5);

    private final int styleId;

    ImpactFrameStyle(int styleId) {
        this.styleId = styleId;
    }

    /**
     * Resolves the shader phase for a given normalized progress [0..1]:
     * <ul>
     *   <li>0.0 = normal polarity (dark/light)</li>
     *   <li>1.0 = inverted polarity</li>
     *   <li>2.0 = solid light flash with subtle dark accents</li>
     *   <li>3.0 = solid dark flash with subtle light accents</li>
     * </ul>
     */
    public float resolvePhase(float progress, int durationTicks) {
        return switch (this) {
            case CLASSIC_CLASH -> {
                if (progress < 0.18F) yield 1.0F;
                if (progress < 0.55F) yield 0.0F;
                if (progress < 0.75F) yield 1.0F;
                yield 0.0F;
            }
            case INK_SPLASH -> {
                if (progress < 0.18F) yield 2.0F;
                if (progress < 0.68F) yield 0.0F;
                yield 1.0F;
            }
            case POWER_SHOCKWAVE -> {
                if (progress < 0.58F) yield 0.0F;
                yield 1.0F;
            }
            case ACTION_BEAT -> {
                if (progress < 0.25F) yield 0.0F;
                if (progress < 0.62F) yield 1.0F;
                yield 0.0F;
            }
            case CLASSIC_BW -> 0.0F;
            case INVERTED -> 1.0F;
        };
    }

    public static ImpactFrameStyle byName(String name) {
        if (name == null || name.isBlank()) {
            return CLASSIC_CLASH;
        }
        String normalized = name.trim().toUpperCase(Locale.ROOT);
        for (ImpactFrameStyle style : values()) {
            if (style.name().equals(normalized)) {
                return style;
            }
        }
        return CLASSIC_CLASH;
    }
}
