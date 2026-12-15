package com.goo.goo_lib.common.physics;

import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsBodyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsConstraintConfig;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Thread-safe commands sent from the main server thread to {@link PhysicsThread}.
 */
public sealed interface PhysicsCommand permits
        PhysicsCommand.AddBody,
        PhysicsCommand.RemoveBody,
        PhysicsCommand.ApplyForce,
        PhysicsCommand.ApplyImpulse,
        PhysicsCommand.ApplyImpulseAtPoint,
        PhysicsCommand.ApplyTorque,
        PhysicsCommand.ApplyAngularImpulse,
        PhysicsCommand.SetBodyTransform,
        PhysicsCommand.SetLinearVelocity,
        PhysicsCommand.SetAngularVelocity,
        PhysicsCommand.SetMotionType,
        PhysicsCommand.ActivateBody,
        PhysicsCommand.AddConstraint,
        PhysicsCommand.RemoveConstraint,
        PhysicsCommand.UpdateTerrainSection,
        PhysicsCommand.RemoveTerrainSection,
        PhysicsCommand.UpsertEntityProxy,
        PhysicsCommand.RemoveEntityProxy,
        PhysicsCommand.UpdateFluidSamples,
        PhysicsCommand.SetGravity,
        PhysicsCommand.WakeBodiesInBox,
        PhysicsCommand.RegisterCollisionGroup {

    record AddBody(int bodyId, PhysicsBodyConfig config) implements PhysicsCommand {
    }

    record RemoveBody(int bodyId) implements PhysicsCommand {
    }

    record ApplyForce(int bodyId, Vec3 force) implements PhysicsCommand {
    }

    record ApplyImpulse(int bodyId, Vec3 impulse) implements PhysicsCommand {
    }

    record ApplyImpulseAtPoint(int bodyId, Vec3 impulse, Vec3 worldPoint) implements PhysicsCommand {
    }

    record ApplyTorque(int bodyId, Vec3 torque) implements PhysicsCommand {
    }

    record ApplyAngularImpulse(int bodyId, Vec3 impulse) implements PhysicsCommand {
    }

    record SetBodyTransform(int bodyId, @Nullable Vec3 pos, @Nullable Quaternionf rot, boolean activate) implements PhysicsCommand {
    }

    record SetLinearVelocity(int bodyId, Vec3 velocity) implements PhysicsCommand {
    }

    record SetAngularVelocity(int bodyId, Vec3 velocity) implements PhysicsCommand {
    }

    record SetMotionType(int bodyId, MotionType motionType, boolean activate) implements PhysicsCommand {
    }

    record ActivateBody(int bodyId) implements PhysicsCommand {
    }

    record AddConstraint(int constraintId, PhysicsConstraintConfig config) implements PhysicsCommand {
    }

    record RemoveConstraint(int constraintId) implements PhysicsCommand {
    }

    record UpdateTerrainSection(SectionPos sectionPos, List<AABB> boxes) implements PhysicsCommand {
    }

    record RemoveTerrainSection(SectionPos sectionPos) implements PhysicsCommand {
    }

    record UpsertEntityProxy(UUID entityUuid, AABB bounds, Vec3 velocity) implements PhysicsCommand {
    }

    record RemoveEntityProxy(UUID entityUuid) implements PhysicsCommand {
    }

    record FluidSample(double surfaceY, Vec3 flowVelocity, float verticalBubbleAccel) {
        public FluidSample(double surfaceY, Vec3 flowVelocity) {
            this(surfaceY, flowVelocity, 0.0f);
        }
    }

    record UpdateFluidSamples(Map<Integer, FluidSample> samples) implements PhysicsCommand {
    }

    record SetGravity(Vec3 gravity) implements PhysicsCommand {
    }

    record WakeBodiesInBox(AABB box) implements PhysicsCommand {
    }

    record RegisterCollisionGroup(int groupId, int numSubGroups, List<int[]> disabledPairs) implements PhysicsCommand {
    }
}
