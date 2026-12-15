package com.goo.goo_lib.util.lightning;

/**
 * Geometry rendering mode for a {@link LightningInstance}.
 */
public enum LightningRenderMode {
    /** Camera-facing 2D ribbon quads using the analytical radial-falloff shader (default). */
    BILLBOARD_2D,
    /** Continuous 3D tapered square-tube geometry with a solid core and inverted-hull outline. */
    CUBOID_3D
}
