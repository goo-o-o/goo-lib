package com.goo.goo_lib.common.physics.ragdoll;

import com.goo.goo_lib.common.physics.api.PhysicsShape;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;

/**
 * Server-side anatomical blueprint describing the rigid-body limbs and joint constraints
 * of a ragdoll archetype (humanoid, quadruped, creeper, spider, or custom entity).
 * <p>
 * Each {@link LimbSpec} maps by {@code partName} to a {@code ModelPart} on the client
 * (e.g. {@code "head"}, {@code "body"}, {@code "left_arm"}, {@code "right_leg"}).
 */
public record RagdollProfile(
        float baseMass,
        List<LimbSpec> limbs,
        List<JointSpec> joints
) {
    /**
     * Default total mass (kg) used by built-in ragdoll profiles when no per-spawn override is provided.
     */
    public static final float DEFAULT_BASE_MASS = 500.0f;
    /**
     * Specification for a single rigid-body limb in local ragdoll space (feet at {@code y = 0}).
     */
    public record LimbSpec(
            String partName,
            Vec3 offset,
            Vector3f halfExtents,
            float massFraction,
            boolean useCapsule
    ) {
        public PhysicsShape toShape(float scale) {
            if (useCapsule) {
                float rad = Math.max(0.04f, Math.min(halfExtents.x, halfExtents.z) * scale);
                float hh = Math.max(0.04f, halfExtents.y * scale - rad);
                return PhysicsShape.capsule(hh, rad);
            }
            return PhysicsShape.box(
                    Math.max(0.04f, halfExtents.x * scale),
                    Math.max(0.04f, halfExtents.y * scale),
                    Math.max(0.04f, halfExtents.z * scale)
            );
        }
    }

    /**
     * Specification for a {@code SwingTwist} joint connecting {@code parentPart} to {@code childPart}.
     */
    public record JointSpec(
            String parentPart,
            String childPart,
            Vec3 anchorOffset,
            Vector3f twistAxis,
            Vector3f planeAxis,
            float normalHalfConeRad,
            float planeHalfConeRad,
            float twistMinRad,
            float twistMaxRad
    ) {
    }

    public static final RagdollProfile HUMANOID = new RagdollProfile(
            DEFAULT_BASE_MASS,
            List.of(
                    new LimbSpec("body", new Vec3(0, 1.125, 0), new Vector3f(0.25f, 0.375f, 0.125f), 0.45f, false),
                    new LimbSpec("head", new Vec3(0, 1.75, 0), new Vector3f(0.25f, 0.25f, 0.25f), 0.12f, false),
                    new LimbSpec("left_arm", new Vec3(-0.375, 1.125, 0), new Vector3f(0.125f, 0.375f, 0.125f), 0.08f, false),
                    new LimbSpec("right_arm", new Vec3(0.375, 1.125, 0), new Vector3f(0.125f, 0.375f, 0.125f), 0.08f, false),
                    new LimbSpec("left_leg", new Vec3(-0.125, 0.375, 0), new Vector3f(0.125f, 0.375f, 0.125f), 0.135f, false),
                    new LimbSpec("right_leg", new Vec3(0.125, 0.375, 0), new Vector3f(0.125f, 0.375f, 0.125f), 0.135f, false)
            ),
            List.of(
                    new JointSpec("body", "head", new Vec3(0, 1.50, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1), 0.9f, 0.9f, -0.8f, 0.8f),
                    new JointSpec("body", "left_arm", new Vec3(-0.25, 1.42, 0), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 1.8f, 1.4f, -1.2f, 1.2f),
                    new JointSpec("body", "right_arm", new Vec3(0.25, 1.42, 0), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 1.8f, 1.4f, -1.2f, 1.2f),
                    new JointSpec("body", "left_leg", new Vec3(-0.125, 0.75, 0), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 1.5f, 0.9f, -0.6f, 0.6f),
                    new JointSpec("body", "right_leg", new Vec3(0.125, 0.75, 0), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 1.5f, 0.9f, -0.6f, 0.6f)
            )
    );

    public static final RagdollProfile QUADRUPED = new RagdollProfile(
            DEFAULT_BASE_MASS,
            List.of(
                    new LimbSpec("body", new Vec3(0, 0.65, 0), new Vector3f(0.28f, 0.25f, 0.45f), 0.50f, false),
                    new LimbSpec("head", new Vec3(0, 0.85, 0.55), new Vector3f(0.22f, 0.22f, 0.22f), 0.14f, false),
                    new LimbSpec("right_hind_leg", new Vec3(-0.18, 0.25, -0.32), new Vector3f(0.11f, 0.25f, 0.11f), 0.09f, false),
                    new LimbSpec("left_hind_leg", new Vec3(0.18, 0.25, -0.32), new Vector3f(0.11f, 0.25f, 0.11f), 0.09f, false),
                    new LimbSpec("right_front_leg", new Vec3(-0.18, 0.25, 0.32), new Vector3f(0.11f, 0.25f, 0.11f), 0.09f, false),
                    new LimbSpec("left_front_leg", new Vec3(0.18, 0.25, 0.32), new Vector3f(0.11f, 0.25f, 0.11f), 0.09f, false)
            ),
            List.of(
                    new JointSpec("body", "head", new Vec3(0, 0.75, 0.42), new Vector3f(0, 0, 1), new Vector3f(0, 1, 0), 0.7f, 0.6f, -0.4f, 0.4f),
                    new JointSpec("body", "right_hind_leg", new Vec3(-0.18, 0.45, -0.32), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 0.9f, 0.5f, -0.3f, 0.3f),
                    new JointSpec("body", "left_hind_leg", new Vec3(0.18, 0.45, -0.32), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 0.9f, 0.5f, -0.3f, 0.3f),
                    new JointSpec("body", "right_front_leg", new Vec3(-0.18, 0.45, 0.32), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 0.9f, 0.5f, -0.3f, 0.3f),
                    new JointSpec("body", "left_front_leg", new Vec3(0.18, 0.45, 0.32), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 0.9f, 0.5f, -0.3f, 0.3f)
            )
    );

    public static final RagdollProfile CREEPER = new RagdollProfile(
            DEFAULT_BASE_MASS,
            List.of(
                    new LimbSpec("body", new Vec3(0, 0.75, 0), new Vector3f(0.22f, 0.375f, 0.14f), 0.45f, false),
                    new LimbSpec("head", new Vec3(0, 1.375, 0), new Vector3f(0.25f, 0.25f, 0.25f), 0.19f, false),
                    new LimbSpec("right_hind_leg", new Vec3(-0.12, 0.1875, -0.18), new Vector3f(0.12f, 0.1875f, 0.12f), 0.09f, false),
                    new LimbSpec("left_hind_leg", new Vec3(0.12, 0.1875, -0.18), new Vector3f(0.12f, 0.1875f, 0.12f), 0.09f, false),
                    new LimbSpec("right_front_leg", new Vec3(-0.12, 0.1875, 0.18), new Vector3f(0.12f, 0.1875f, 0.12f), 0.09f, false),
                    new LimbSpec("left_front_leg", new Vec3(0.12, 0.1875, 0.18), new Vector3f(0.12f, 0.1875f, 0.12f), 0.09f, false)
            ),
            List.of(
                    new JointSpec("body", "head", new Vec3(0, 1.125, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1), 0.65f, 0.65f, -0.4f, 0.4f),
                    new JointSpec("body", "right_hind_leg", new Vec3(-0.12, 0.375, -0.18), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 0.8f, 0.5f, -0.3f, 0.3f),
                    new JointSpec("body", "left_hind_leg", new Vec3(0.12, 0.375, -0.18), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 0.8f, 0.5f, -0.3f, 0.3f),
                    new JointSpec("body", "right_front_leg", new Vec3(-0.12, 0.375, 0.18), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 0.8f, 0.5f, -0.3f, 0.3f),
                    new JointSpec("body", "left_front_leg", new Vec3(0.12, 0.375, 0.18), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), 0.8f, 0.5f, -0.3f, 0.3f)
            )
    );

    public static final RagdollProfile SPIDER = new RagdollProfile(
            DEFAULT_BASE_MASS,
            List.of(
                    new LimbSpec("body0", new Vec3(0, 0.35, 0.0), new Vector3f(0.25f, 0.20f, 0.25f), 0.35f, false),
                    new LimbSpec("body1", new Vec3(0, 0.40, -0.50), new Vector3f(0.32f, 0.24f, 0.35f), 0.45f, false),
                    new LimbSpec("head", new Vec3(0, 0.35, 0.40), new Vector3f(0.22f, 0.20f, 0.22f), 0.20f, false)
            ),
            List.of(
                    new JointSpec("body0", "head", new Vec3(0, 0.35, 0.22), new Vector3f(0, 0, 1), new Vector3f(0, 1, 0), 0.6f, 0.5f, -0.3f, 0.3f),
                    new JointSpec("body0", "body1", new Vec3(0, 0.38, -0.22), new Vector3f(0, 0, -1), new Vector3f(0, 1, 0), 0.6f, 0.5f, -0.3f, 0.3f)
            )
    );

    /**
     * Generates a two-part (torso + head) fallback profile scaled to any entity's bounding box.
     */
    public static RagdollProfile generic(EntityDimensions dims) {
        float w = Math.max(0.2f, dims.width() * 0.45f);
        float h = Math.max(0.3f, dims.height());
        float bodyH = h * 0.35f;
        float headR = Math.min(w, h * 0.18f);
        return new RagdollProfile(
                Math.max(DEFAULT_BASE_MASS, dims.width() * dims.width() * dims.height() * 50.0f),
                List.of(
                        new LimbSpec("body", new Vec3(0, bodyH, 0), new Vector3f(w, bodyH, w * 0.7f), 0.75f, false),
                        new LimbSpec("head", new Vec3(0, bodyH * 2.0f + headR, 0), new Vector3f(headR, headR, headR), 0.25f, false)
                ),
                List.of(
                        new JointSpec("body", "head", new Vec3(0, bodyH * 2.0f, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1), 0.7f, 0.7f, -0.5f, 0.5f)
                )
        );
    }
}
