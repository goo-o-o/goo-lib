package com.goo.goo_lib.common.physics.api;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Convenience static API for applying explosions, radial forces, vortex pulls,
 * directional wind/conveyor forces, and targeted launches to {@link PhysicsWorld}
 * and {@link PhysicsBody} instances.
 */
public final class PhysicsForceUtil {
    private PhysicsForceUtil() {
    }

    /**
     * Applies a blast impulse (with radial distance falloff and upward lift) to all
     * dynamic bodies within {@code radius} of {@code center}.
     */
    public static void explode(PhysicsWorld world, Vec3 center, float radius, float strength, float upwardLift) {
        world.applyExplosion(center, radius, strength, upwardLift);
    }

    /**
     * Applies a radial impulse to all dynamic bodies within {@code radius}.
     * Positive {@code strength} pushes outward; negative {@code strength} pulls inward.
     */
    public static void radialForce(PhysicsWorld world, Vec3 center, float radius, float strength) {
        world.applyRadialForce(center, radius, strength);
    }

    /**
     * Pulls all dynamic bodies within {@code radius} toward {@code center}.
     */
    public static void vortexPull(PhysicsWorld world, Vec3 center, float radius, float strength) {
        world.applyRadialForce(center, radius, -Math.abs(strength));
    }

    /**
     * Applies a uniform force vector (e.g. wind or updraft) to all dynamic bodies intersecting {@code area}.
     */
    public static void directionalForce(PhysicsWorld world, AABB area, Vec3 force) {
        world.applyDirectionalForce(area, force);
    }

    /**
     * Launches {@code body} directly toward {@code target} at {@code speed} (m/s).
     */
    public static void launchAt(PhysicsBody body, Vec3 target, double speed) {
        body.launchToward(target, speed);
    }
}
