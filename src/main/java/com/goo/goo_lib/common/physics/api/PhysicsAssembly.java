package com.goo.goo_lib.common.physics.api;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Groups multiple {@link PhysicsBody} handles and {@link PhysicsConstraint}s under a single lifecycle
 * (ideal for ragdolls, vehicles, and articulated contraptions).
 */
public final class PhysicsAssembly {
    private final List<PhysicsBody> bodies = new ArrayList<>();
    private final List<PhysicsConstraint> constraints = new ArrayList<>();

    public void addBody(PhysicsBody body) {
        bodies.add(body);
    }

    public void addConstraint(PhysicsConstraint constraint) {
        constraints.add(constraint);
    }

    public List<PhysicsBody> getBodies() {
        return Collections.unmodifiableList(bodies);
    }

    public List<PhysicsConstraint> getConstraints() {
        return Collections.unmodifiableList(constraints);
    }

    public void applyImpulseToAll(Vec3 impulse) {
        for (PhysicsBody body : bodies) {
            body.applyImpulse(impulse);
        }
    }

    public void remove() {
        for (PhysicsConstraint c : constraints) {
            c.remove();
        }
        for (PhysicsBody b : bodies) {
            b.remove();
        }
        constraints.clear();
        bodies.clear();
    }

    /**
     * Spawns a 6-part humanoid ragdoll (torso, head, 2 arms, 2 legs) connected by
     * SwingTwist and Hinge constraints.
     */
    public static PhysicsAssembly createHumanoidRagdoll(PhysicsWorld world, Vec3 origin, float scale) {
        PhysicsAssembly assembly = new PhysicsAssembly();

        PhysicsBody torso = world.createBody(PhysicsBodyConfig.builder(
                        PhysicsShape.box(0.22f * scale, 0.35f * scale, 0.14f * scale),
                        origin.add(0, 1.05 * scale, 0))
                .mass(35.0f * scale)
                .linearDamping(0.15f)
                .angularDamping(0.25f)
                .build());

        PhysicsBody head = world.createBody(PhysicsBodyConfig.builder(
                        PhysicsShape.sphere(0.18f * scale),
                        origin.add(0, 1.60 * scale, 0))
                .mass(6.0f * scale)
                .linearDamping(0.15f)
                .angularDamping(0.3f)
                .build());

        PhysicsBody leftArm = world.createBody(PhysicsBodyConfig.builder(
                        PhysicsShape.capsule(0.22f * scale, 0.08f * scale),
                        origin.add(-0.34 * scale, 1.08 * scale, 0))
                .mass(5.0f * scale)
                .linearDamping(0.15f)
                .angularDamping(0.25f)
                .build());

        PhysicsBody rightArm = world.createBody(PhysicsBodyConfig.builder(
                        PhysicsShape.capsule(0.22f * scale, 0.08f * scale),
                        origin.add(0.34 * scale, 1.08 * scale, 0))
                .mass(5.0f * scale)
                .linearDamping(0.15f)
                .angularDamping(0.25f)
                .build());

        PhysicsBody leftLeg = world.createBody(PhysicsBodyConfig.builder(
                        PhysicsShape.capsule(0.26f * scale, 0.09f * scale),
                        origin.add(-0.12 * scale, 0.38 * scale, 0))
                .mass(10.0f * scale)
                .linearDamping(0.15f)
                .angularDamping(0.25f)
                .build());

        PhysicsBody rightLeg = world.createBody(PhysicsBodyConfig.builder(
                        PhysicsShape.capsule(0.26f * scale, 0.09f * scale),
                        origin.add(0.12 * scale, 0.38 * scale, 0))
                .mass(10.0f * scale)
                .linearDamping(0.15f)
                .angularDamping(0.25f)
                .build());

        assembly.addBody(torso);
        assembly.addBody(head);
        assembly.addBody(leftArm);
        assembly.addBody(rightArm);
        assembly.addBody(leftLeg);
        assembly.addBody(rightLeg);

        Vector3f up = new Vector3f(0, 1, 0);
        Vector3f down = new Vector3f(0, -1, 0);
        Vector3f forward = new Vector3f(0, 0, 1);

        // Neck
        assembly.addConstraint(world.createConstraint(new PhysicsConstraintConfig.SwingTwist(
                torso.getId(), head.getId(), origin.add(0, 1.42 * scale, 0),
                up, forward, 0.6f, 0.6f, -0.5f, 0.5f
        )));
        // Shoulders
        assembly.addConstraint(world.createConstraint(new PhysicsConstraintConfig.SwingTwist(
                torso.getId(), leftArm.getId(), origin.add(-0.26 * scale, 1.32 * scale, 0),
                down, forward, 1.3f, 1.0f, -0.8f, 0.8f
        )));
        assembly.addConstraint(world.createConstraint(new PhysicsConstraintConfig.SwingTwist(
                torso.getId(), rightArm.getId(), origin.add(0.26 * scale, 1.32 * scale, 0),
                down, forward, 1.3f, 1.0f, -0.8f, 0.8f
        )));
        // Hips
        assembly.addConstraint(world.createConstraint(new PhysicsConstraintConfig.SwingTwist(
                torso.getId(), leftLeg.getId(), origin.add(-0.12 * scale, 0.68 * scale, 0),
                down, forward, 1.1f, 0.6f, -0.4f, 0.4f
        )));
        assembly.addConstraint(world.createConstraint(new PhysicsConstraintConfig.SwingTwist(
                torso.getId(), rightLeg.getId(), origin.add(0.12 * scale, 0.68 * scale, 0),
                down, forward, 1.1f, 0.6f, -0.4f, 0.4f
        )));

        return assembly;
    }
}
