package com.goo.goo_lib.client.shader.api;

import lombok.Getter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Coordinate space used by procedural core shaders for sampling patterns.
 */
@OnlyIn(Dist.CLIENT)
@Getter
public enum CoordinateSpace {
    /** Uses the shader's built-in default coordinate space. */
    DEFAULT(-1),
    /** Samples patterns in normalized quad UV space ({@code 0..1}). */
    UV(0),
    /** Samples patterns in world-space coordinates relative to camera/world origin. */
    WORLD(1),
    /** Samples patterns in normalized screen-space coordinates. */
    SCREEN(2),
    /** Samples patterns in local model/vertex space. */
    LOCAL(3);

    private final int uniformId;

    CoordinateSpace(int uniformId) {
        this.uniformId = uniformId;
    }
}
