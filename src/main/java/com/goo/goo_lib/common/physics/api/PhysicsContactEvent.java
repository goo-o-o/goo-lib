package com.goo.goo_lib.common.physics.api;

import net.minecraft.world.phys.Vec3;

/**
 * Contact event delivered on the main server thread after a physics step.
 */
public record PhysicsContactEvent(
        Type type,
        int bodyIdA,
        int bodyIdB,
        Vec3 contactPoint,
        Vec3 contactNormal,
        float penetrationDepth
) {
    public enum Type {
        ADDED,
        PERSISTED,
        REMOVED
    }
}
