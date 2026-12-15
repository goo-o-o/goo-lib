package com.goo.goo_lib.common.physics.api;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Result of a raycast or shape-cast against a {@link com.goo.goo_lib.common.physics.PhysicsWorld}.
 */
public record PhysicsRaycastHit(
        @Nullable PhysicsBody body,
        Vec3 hitPosition,
        Vec3 hitNormal,
        float fraction,
        boolean hitTerrain
) {
}
