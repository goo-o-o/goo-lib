package com.goo.goo_lib.client.physics;

import com.goo.goo_lib.common.physics.ragdoll.RagdollProfile;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Client-side utility for inspecting a {@link ModelPart} hierarchy (pivots + cubes)
 * to auto-derive a {@link RagdollProfile} for custom or modded entity models.
 */
public final class ClientModelPartExtractor {
    private static Field childrenField;
    private static Field cubesField;

    private ClientModelPartExtractor() {
    }

    /**
     * Builds a {@link RagdollProfile} from the direct children of {@code rootPart} that contain cubes.
     */
    public static RagdollProfile extractFromRoot(ModelPart rootPart, float totalMass) {
        Map<String, ModelPart> children = getChildren(rootPart);
        List<RagdollProfile.LimbSpec> limbs = new ArrayList<>();
        List<RagdollProfile.JointSpec> joints = new ArrayList<>();

        int count = 0;
        for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
            List<ModelPart.Cube> cubes = getCubes(entry.getValue());
            if (!cubes.isEmpty()) count++;
        }
        float massFrac = count > 0 ? (1.0f / count) : 1.0f;

        String rootName = null;
        for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
            String name = entry.getKey();
            ModelPart part = entry.getValue();
            List<ModelPart.Cube> cubes = getCubes(part);
            if (cubes.isEmpty()) continue;

            Vector3f min = new Vector3f(Float.MAX_VALUE);
            Vector3f max = new Vector3f(-Float.MAX_VALUE);
            for (ModelPart.Cube c : cubes) {
                min.min(new Vector3f(c.minX, c.minY, c.minZ));
                max.max(new Vector3f(c.maxX, c.maxY, c.maxZ));
            }
            Vector3f half = max.sub(min, new Vector3f()).mul(0.5f / 16.0f);
            Vector3f centerLocal = min.add(max, new Vector3f()).mul(0.5f / 16.0f);
            // Convert ModelPart space (Y-down, 1/16th block, 24px = ground) to Y-up ragdoll space
            Vec3 offset = new Vec3(
                    part.x / 16.0 + centerLocal.x,
                    (24.0 - part.y) / 16.0 - centerLocal.y,
                    part.z / 16.0 + centerLocal.z
            );
            limbs.add(new RagdollProfile.LimbSpec(name, offset, half, massFrac, false));

            if (rootName == null) {
                rootName = name;
            } else {
                Vec3 jointAnchor = new Vec3(part.x / 16.0, (24.0 - part.y) / 16.0, part.z / 16.0);
                joints.add(new RagdollProfile.JointSpec(
                        rootName, name, jointAnchor,
                        new Vector3f(0, -1, 0), new Vector3f(0, 0, 1),
                        1.0f, 0.7f, -0.4f, 0.4f
                ));
            }
        }

        if (limbs.isEmpty()) {
            limbs.add(new RagdollProfile.LimbSpec("body", new Vec3(0, 0.5, 0), new Vector3f(0.3f, 0.5f, 0.3f), 1.0f, false));
        }
        return new RagdollProfile(totalMass, limbs, joints);
    }

    @SuppressWarnings("unchecked")
    public static Map<String, ModelPart> getChildren(ModelPart part) {
        try {
            if (childrenField == null) {
                for (Field f : ModelPart.class.getDeclaredFields()) {
                    if (Map.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        childrenField = f;
                        break;
                    }
                }
            }
            if (childrenField != null) {
                return (Map<String, ModelPart>) childrenField.get(part);
            }
        } catch (Throwable ignored) {
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    public static List<ModelPart.Cube> getCubes(ModelPart part) {
        try {
            if (cubesField == null) {
                for (Field f : ModelPart.class.getDeclaredFields()) {
                    if (List.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        cubesField = f;
                        break;
                    }
                }
            }
            if (cubesField != null) {
                return (List<ModelPart.Cube>) cubesField.get(part);
            }
        } catch (Throwable ignored) {
        }
        return List.of();
    }

    @Nullable
    public static ModelPart findPartByName(ModelPart root, String targetName) {
        Map<String, ModelPart> children = getChildren(root);
        ModelPart direct = children.get(targetName);
        if (direct != null) return direct;
        for (ModelPart child : children.values()) {
            ModelPart found = findPartByName(child, targetName);
            if (found != null) return found;
        }
        return null;
    }
}
