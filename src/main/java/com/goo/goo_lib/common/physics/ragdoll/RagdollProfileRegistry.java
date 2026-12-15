package com.goo.goo_lib.common.physics.ragdoll;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.api.BuoyancyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsAssembly;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import com.goo.goo_lib.common.physics.api.PhysicsBodyBehavior;
import com.goo.goo_lib.common.physics.api.PhysicsBodyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsConstraintConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Registry mapping {@link EntityType}s to {@link RagdollProfile} skeletons and spawning
 * articulated {@link PhysicsAssembly} ragdolls.
 * <p>
 * Downstream mods can register custom profiles via {@link #register(EntityType, RagdollProfile)}
 * or dynamic resolvers via {@link #registerFallbackResolver(Function)}.
 */
public final class RagdollProfileRegistry {
    private static final Map<EntityType<?>, RagdollProfile> PROFILES = new ConcurrentHashMap<>();
    private static final List<Function<EntityType<?>, @Nullable RagdollProfile>> RESOLVERS = new CopyOnWriteArrayList<>();

    static {
        // Humanoids
        for (EntityType<?> t : List.of(
                EntityType.PLAYER, EntityType.ZOMBIE, EntityType.HUSK, EntityType.DROWNED,
                EntityType.ZOMBIE_VILLAGER, EntityType.SKELETON, EntityType.STRAY, EntityType.WITHER_SKELETON,
                EntityType.BOGGED, EntityType.PIGLIN, EntityType.PIGLIN_BRUTE, EntityType.ZOMBIFIED_PIGLIN,
                EntityType.VILLAGER, EntityType.WANDERING_TRADER, EntityType.PILLAGER, EntityType.VINDICATOR,
                EntityType.EVOKER, EntityType.ILLUSIONER, EntityType.WITCH, EntityType.ENDERMAN,
                EntityType.IRON_GOLEM, EntityType.SNOW_GOLEM, EntityType.BLAZE
        )) {
            PROFILES.put(t, RagdollProfile.HUMANOID);
        }

        // Quadrupeds
        for (EntityType<?> t : List.of(
                EntityType.PIG, EntityType.COW, EntityType.MOOSHROOM, EntityType.SHEEP,
                EntityType.WOLF, EntityType.FOX, EntityType.GOAT, EntityType.HORSE,
                EntityType.DONKEY, EntityType.MULE, EntityType.LLAMA, EntityType.CAT,
                EntityType.OCELOT, EntityType.PANDA, EntityType.POLAR_BEAR, EntityType.RAVAGER,
                EntityType.HOGLIN, EntityType.ZOGLIN, EntityType.STRIDER, EntityType.SNIFFER,
                EntityType.CAMEL, EntityType.ARMADILLO, EntityType.TURTLE, EntityType.AXOLOTL
        )) {
            PROFILES.put(t, RagdollProfile.QUADRUPED);
        }

        PROFILES.put(EntityType.CREEPER, RagdollProfile.CREEPER);
        PROFILES.put(EntityType.SPIDER, RagdollProfile.SPIDER);
        PROFILES.put(EntityType.CAVE_SPIDER, RagdollProfile.SPIDER);
    }

    private RagdollProfileRegistry() {
    }

    /**
     * Registers (or overrides) the {@link RagdollProfile} for a specific {@link EntityType}.
     */
    public static void register(EntityType<?> entityType, RagdollProfile profile) {
        PROFILES.put(Objects.requireNonNull(entityType), Objects.requireNonNull(profile));
    }

    /**
     * Registers a fallback resolver invoked when an {@link EntityType} has no explicit entry.
     */
    public static void registerFallbackResolver(Function<EntityType<?>, @Nullable RagdollProfile> resolver) {
        RESOLVERS.add(Objects.requireNonNull(resolver));
    }

    /**
     * Resolves the {@link RagdollProfile} for {@code entityType}, falling back to custom
     * resolvers and then a generic bounding-box profile.
     */
    public static RagdollProfile resolve(EntityType<?> entityType) {
        RagdollProfile direct = PROFILES.get(entityType);
        if (direct != null) {
            return direct;
        }
        for (var resolver : RESOLVERS) {
            RagdollProfile resolved = resolver.apply(entityType);
            if (resolved != null) {
                return resolved;
            }
        }
        return RagdollProfile.generic(entityType.getDimensions());
    }

    private static final PhysicsBodyBehavior RAGDOLL_BEHAVIOR = new PhysicsBodyBehavior() {
        @Override
        public float getPushResistanceMultiplier(Entity entity, PhysicsBody body) {
            return 0.65f;
        }
    };

    /**
     * Spawns an articulated ragdoll for {@code entityType} at {@code origin} in {@code world}.
     *
     * @param playerSkinUuid optional player UUID so {@code minecraft:player} ragdolls render that player's skin
     */
    public static PhysicsAssembly spawnRagdoll(
            PhysicsWorld world,
            EntityType<?> entityType,
            Vec3 origin,
            float scale,
            @Nullable UUID playerSkinUuid
    ) {
        return spawnRagdoll(world, entityType, origin, scale, playerSkinUuid, new CompoundTag(), Vec3.ZERO);
    }

    /**
     * Spawns an articulated ragdoll with optional NBT property overrides ({@code mass}, {@code friction},
     * {@code restitution}, {@code linearDamping}, {@code angularDamping}, {@code gravity}, {@code buoyancy},
     * {@code waterDrag}, {@code entityCollidable}, {@code persistent}) and initial velocity.
     */
    public static PhysicsAssembly spawnRagdoll(
            PhysicsWorld world,
            EntityType<?> entityType,
            Vec3 origin,
            float scale,
            @Nullable UUID playerSkinUuid,
            CompoundTag params,
            Vec3 initialVelocity
    ) {
        RagdollProfile profile = resolve(entityType);
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(entityType);
        float heightScale = scale * (entityType == EntityType.PLAYER ? 1.0f : Math.max(0.4f, entityType.getDimensions().height() / 1.8f));

        List<RagdollProfile.LimbSpec> limbs = profile.limbs();
        Map<String, Integer> subGroupIndices = new HashMap<>();
        for (int i = 0; i < limbs.size(); i++) {
            subGroupIndices.put(limbs.get(i).partName(), i);
        }
        List<int[]> disabledPairs = new ArrayList<>();
        for (RagdollProfile.JointSpec joint : profile.joints()) {
            Integer pIdx = subGroupIndices.get(joint.parentPart());
            Integer cIdx = subGroupIndices.get(joint.childPart());
            if (pIdx != null && cIdx != null && !pIdx.equals(cIdx)) {
                disabledPairs.add(new int[]{pIdx, cIdx});
            }
        }
        int collisionGroupId = world.registerCollisionGroup(limbs.size(), disabledPairs);

        float totalMassOverride = params.contains("mass", Tag.TAG_ANY_NUMERIC) ? Math.max(0.5f, params.getFloat("mass")) : -1f;
        float friction = params.contains("friction", Tag.TAG_ANY_NUMERIC) ? Math.max(0f, params.getFloat("friction")) : 0.6f;
        float restitution = params.contains("restitution", Tag.TAG_ANY_NUMERIC) ? Math.max(0f, Math.min(1.5f, params.getFloat("restitution"))) : 0.1f;
        float linDamp = params.contains("linearDamping", Tag.TAG_ANY_NUMERIC) ? Math.max(0f, params.getFloat("linearDamping")) : 0.08f;
        float angDamp = params.contains("angularDamping", Tag.TAG_ANY_NUMERIC) ? Math.max(0f, params.getFloat("angularDamping")) : 0.08f;
        float gravity = params.contains("gravity", Tag.TAG_ANY_NUMERIC) ? params.getFloat("gravity") : 1.0f;
        boolean entityCollidable = params.contains("entityCollidable") && params.getBoolean("entityCollidable");
        boolean persistent = params.contains("persistent") && params.getBoolean("persistent");
        BuoyancyConfig buoyancy = BuoyancyConfig.DEFAULT;
        if (params.contains("buoyancy", Tag.TAG_ANY_NUMERIC)) {
            float factor = params.getFloat("buoyancy");
            if (factor <= 0f) {
                buoyancy = BuoyancyConfig.DISABLED;
            } else {
                float drag = params.contains("waterDrag", Tag.TAG_ANY_NUMERIC) ? params.getFloat("waterDrag") : 0.5f;
                buoyancy = new BuoyancyConfig(true, factor, drag, drag * 0.6f);
            }
        }

        PhysicsAssembly assembly = new PhysicsAssembly();
        Map<String, PhysicsBody> limbsByName = new ConcurrentHashMap<>();

        for (int i = 0; i < limbs.size(); i++) {
            RagdollProfile.LimbSpec limb = limbs.get(i);
            RagdollVisual visual = new RagdollVisual(typeId, limb.partName(), playerSkinUuid);
            float baseTotal = totalMassOverride > 0f ? totalMassOverride : (profile.baseMass() * heightScale);
            float limbMass = Math.max(0.5f, baseTotal * limb.massFraction());

            PhysicsBody body = world.createBody(PhysicsBodyConfig.builder(
                            limb.toShape(heightScale),
                            origin.add(limb.offset().scale(heightScale)))
                    .mass(limbMass)
                    .friction(friction)
                    .restitution(restitution)
                    .linearDamping(linDamp)
                    .angularDamping(angDamp)
                    .gravityFactor(gravity)
                    .linearVelocity(initialVelocity)
                    .entityCollidable(entityCollidable)
                    .persistent(persistent)
                    .buoyancy(buoyancy)
                    .behavior(RAGDOLL_BEHAVIOR)
                    .collisionGroup(collisionGroupId, i)
                    .ragdollVisual(visual)
                    .build());
            if (body != null) {
                limbsByName.put(limb.partName(), body);
                assembly.addBody(body);
            }
        }

        for (RagdollProfile.JointSpec joint : profile.joints()) {
            PhysicsBody parent = limbsByName.get(joint.parentPart());
            PhysicsBody child = limbsByName.get(joint.childPart());
            if (parent == null || child == null) continue;

            assembly.addConstraint(world.createConstraint(new PhysicsConstraintConfig.SwingTwist(
                    parent.getId(),
                    child.getId(),
                    origin.add(joint.anchorOffset().scale(heightScale)),
                    joint.twistAxis(),
                    joint.planeAxis(),
                    joint.normalHalfConeRad(),
                    joint.planeHalfConeRad(),
                    joint.twistMinRad(),
                    joint.twistMaxRad()
            )));
        }

        return assembly;
    }
}
