package com.goo.goo_lib.common.physics;

import com.goo.goo_lib.common.physics.api.PhysicsContactEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;

/**
 * Immutable simulation snapshot published by {@link PhysicsThread} for consumption on the server thread.
 */
public record PhysicsSnapshot(
        Map<Integer, BodyState> bodyStates,
        List<PhysicsContactEvent> contactEvents,
        double lastStepMs,
        int activeBodyCount,
        int totalBodyCount
) {
    public static final PhysicsSnapshot EMPTY = new PhysicsSnapshot(Map.of(), List.of(), 0.0, 0, 0);

    public record BodyState(
            Vec3 position,
            Quaternionf rotation,
            Vec3 linearVelocity,
            Vec3 angularVelocity,
            AABB worldBounds,
            boolean awake
    ) {
    }
}
