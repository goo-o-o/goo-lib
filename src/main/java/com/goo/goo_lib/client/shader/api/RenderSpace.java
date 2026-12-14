package com.goo.goo_lib.client.shader.api;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.Locale;

/**
 * Rendering space / pipeline stage in which a shader or post-processing effect operates.
 */
@OnlyIn(Dist.CLIENT)
public enum RenderSpace {
    /** 3D level rendering (blocks, block entities, entities, items in-world, particles, world-space text). */
    WORLD,
    /** 2D HUD and screen overlay rendering (GUI elements, GUI text, GUI items, widgets, screens). */
    GUI,
    /** Full-screen post-processing applied at {@code AFTER_LEVEL} over the composited world frame. */
    SCREEN;

    /**
     * Returns the lowercase suffix used to disambiguate per-space pipeline keys and debug names.
     *
     * @return the lowercase suffix (e.g. {@code "_world"}, {@code "_gui"}, {@code "_screen"})
     */
    public String suffix() {
        return "_" + this.name().toLowerCase(Locale.ROOT);
    }
}
