package com.goo.goo_lib.common.physics.api;

import com.goo.goo_lib.common.physics.PhysicsLayers;
import com.goo.goo_lib.common.physics.ragdoll.RagdollVisual;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.Optional;

/**
 * Immutable configuration and builder for creating a {@link PhysicsBody}.
 */
public final class PhysicsBodyConfig {
    private record TransformPart(
            Vec3 position,
            Quaternionf rotation,
            Vec3 linearVelocity,
            Vec3 angularVelocity,
            BlockState visualBlock,
            @Nullable RagdollVisual ragdollVisual
    ) {
        static final Codec<TransformPart> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Vec3.CODEC.fieldOf("position").forGetter(TransformPart::position),
                ExtraCodecs.QUATERNIONF.optionalFieldOf("rotation", new Quaternionf()).forGetter(TransformPart::rotation),
                Vec3.CODEC.optionalFieldOf("linear_velocity", Vec3.ZERO).forGetter(TransformPart::linearVelocity),
                Vec3.CODEC.optionalFieldOf("angular_velocity", Vec3.ZERO).forGetter(TransformPart::angularVelocity),
                BlockState.CODEC.optionalFieldOf("visual_block", Blocks.AIR.defaultBlockState()).forGetter(TransformPart::visualBlock),
                RagdollVisual.CODEC.optionalFieldOf("ragdoll_visual").forGetter(t -> Optional.ofNullable(t.ragdollVisual))
        ).apply(instance, (pos, rot, lv, av, vb, rv) -> new TransformPart(pos, rot, lv, av, vb, rv.orElse(null))));
    }

    public static final Codec<PhysicsBodyConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            TransformPart.CODEC.fieldOf("transform").forGetter(c -> new TransformPart(c.position, c.rotation, c.linearVelocity, c.angularVelocity, c.visualBlock, c.ragdollVisual)),
            PhysicsShape.CODEC.fieldOf("shape").forGetter(PhysicsBodyConfig::shape),
            MotionType.CODEC.optionalFieldOf("motion_type", MotionType.DYNAMIC).forGetter(PhysicsBodyConfig::motionType),
            Codec.INT.optionalFieldOf("object_layer", PhysicsLayers.DYNAMIC).forGetter(PhysicsBodyConfig::objectLayer),
            Codec.FLOAT.optionalFieldOf("mass", 10.0f).forGetter(PhysicsBodyConfig::mass),
            Codec.FLOAT.optionalFieldOf("friction", 0.5f).forGetter(PhysicsBodyConfig::friction),
            Codec.FLOAT.optionalFieldOf("restitution", 0.2f).forGetter(PhysicsBodyConfig::restitution),
            Codec.FLOAT.optionalFieldOf("linear_damping", 0.05f).forGetter(PhysicsBodyConfig::linearDamping),
            Codec.FLOAT.optionalFieldOf("angular_damping", 0.05f).forGetter(PhysicsBodyConfig::angularDamping),
            Codec.FLOAT.optionalFieldOf("gravity_factor", 1.0f).forGetter(PhysicsBodyConfig::gravityFactor),
            Codec.BOOL.optionalFieldOf("use_ccd", false).forGetter(PhysicsBodyConfig::useCcd),
            Codec.BOOL.optionalFieldOf("entity_collidable", true).forGetter(PhysicsBodyConfig::entityCollidable),
            BuoyancyConfig.CODEC.optionalFieldOf("buoyancy", BuoyancyConfig.DEFAULT).forGetter(PhysicsBodyConfig::buoyancy),
            Codec.BOOL.optionalFieldOf("persistent", false).forGetter(PhysicsBodyConfig::persistent),
            Codec.BOOL.optionalFieldOf("sync_to_client", true).forGetter(PhysicsBodyConfig::syncToClient)
    ).apply(instance, (tx, shape, motionType, objectLayer, mass, friction, restitution,
                       linearDamping, angularDamping, gravityFactor, useCcd, entityCollidable,
                       buoyancy, persistent, syncToClient) -> new PhysicsBodyConfig(
            tx.position(), tx.rotation(), tx.linearVelocity(), tx.angularVelocity(),
            shape, motionType, objectLayer, mass, friction, restitution,
            linearDamping, angularDamping, gravityFactor, useCcd, entityCollidable,
            buoyancy, persistent, syncToClient, tx.visualBlock(), tx.ragdollVisual()
    )));

    private final Vec3 position;
    private final Quaternionf rotation;
    private final Vec3 linearVelocity;
    private final Vec3 angularVelocity;
    private final PhysicsShape shape;
    private final MotionType motionType;
    private final int objectLayer;
    private final float mass;
    private final float friction;
    private final float restitution;
    private final float linearDamping;
    private final float angularDamping;
    private final float gravityFactor;
    private final boolean useCcd;
    private final boolean entityCollidable;
    private final BuoyancyConfig buoyancy;
    private final boolean persistent;
    private final boolean syncToClient;
    private final BlockState visualBlock;
    @Nullable
    private final RagdollVisual ragdollVisual;

    public PhysicsBodyConfig(
            Vec3 position,
            Quaternionf rotation,
            Vec3 linearVelocity,
            Vec3 angularVelocity,
            PhysicsShape shape,
            MotionType motionType,
            int objectLayer,
            float mass,
            float friction,
            float restitution,
            float linearDamping,
            float angularDamping,
            float gravityFactor,
            boolean useCcd,
            boolean entityCollidable,
            BuoyancyConfig buoyancy,
            boolean persistent,
            boolean syncToClient,
            BlockState visualBlock,
            @Nullable RagdollVisual ragdollVisual
    ) {
        this.position = position;
        this.rotation = new Quaternionf(rotation);
        this.linearVelocity = linearVelocity;
        this.angularVelocity = angularVelocity;
        this.shape = shape;
        this.motionType = motionType;
        this.objectLayer = objectLayer;
        this.mass = mass;
        this.friction = friction;
        this.restitution = restitution;
        this.linearDamping = linearDamping;
        this.angularDamping = angularDamping;
        this.gravityFactor = gravityFactor;
        this.useCcd = useCcd;
        this.entityCollidable = entityCollidable;
        this.buoyancy = buoyancy;
        this.persistent = persistent;
        this.syncToClient = syncToClient;
        this.visualBlock = visualBlock != null ? visualBlock : Blocks.AIR.defaultBlockState();
        this.ragdollVisual = ragdollVisual;
        this.behavior = PhysicsBodyBehavior.getDefault();
        this.collisionGroupId = -1;
        this.collisionSubGroupId = 0;
    }

    private PhysicsBodyBehavior behavior;
    private int collisionGroupId;
    private int collisionSubGroupId;

    private PhysicsBodyConfig(
            Vec3 position,
            Quaternionf rotation,
            Vec3 linearVelocity,
            Vec3 angularVelocity,
            PhysicsShape shape,
            MotionType motionType,
            int objectLayer,
            float mass,
            float friction,
            float restitution,
            float linearDamping,
            float angularDamping,
            float gravityFactor,
            boolean useCcd,
            boolean entityCollidable,
            BuoyancyConfig buoyancy,
            boolean persistent,
            boolean syncToClient,
            BlockState visualBlock,
            @Nullable RagdollVisual ragdollVisual,
            PhysicsBodyBehavior behavior,
            int collisionGroupId,
            int collisionSubGroupId
    ) {
        this(position, rotation, linearVelocity, angularVelocity, shape, motionType, objectLayer,
                mass, friction, restitution, linearDamping, angularDamping, gravityFactor, useCcd,
                entityCollidable, buoyancy, persistent, syncToClient, visualBlock, ragdollVisual);
        this.behavior = behavior != null ? behavior : PhysicsBodyBehavior.getDefault();
        this.collisionGroupId = collisionGroupId;
        this.collisionSubGroupId = collisionSubGroupId;
    }

    public static Builder builder(PhysicsShape shape, Vec3 position) {
        return new Builder(shape, position);
    }

    public Builder toBuilder() {
        return new Builder(shape, position)
                .rotation(rotation)
                .linearVelocity(linearVelocity)
                .angularVelocity(angularVelocity)
                .motionType(motionType)
                .objectLayer(objectLayer)
                .mass(mass)
                .friction(friction)
                .restitution(restitution)
                .linearDamping(linearDamping)
                .angularDamping(angularDamping)
                .gravityFactor(gravityFactor)
                .useCcd(useCcd)
                .entityCollidable(entityCollidable)
                .buoyancy(buoyancy)
                .persistent(persistent)
                .syncToClient(syncToClient)
                .visualBlock(visualBlock)
                .ragdollVisual(ragdollVisual)
                .behavior(behavior)
                .collisionGroup(collisionGroupId, collisionSubGroupId);
    }

    public PhysicsBodyConfig withTransform(Vec3 pos, Quaternionf rot, Vec3 linVel, Vec3 angVel) {
        return new PhysicsBodyConfig(
                pos, rot, linVel, angVel, shape, motionType, objectLayer,
                mass, friction, restitution, linearDamping, angularDamping,
                gravityFactor, useCcd, entityCollidable, buoyancy, persistent, syncToClient,
                visualBlock, ragdollVisual, behavior, collisionGroupId, collisionSubGroupId
        );
    }

    public Vec3 position() { return position; }
    public Quaternionf rotation() { return new Quaternionf(rotation); }
    public Vec3 linearVelocity() { return linearVelocity; }
    public Vec3 angularVelocity() { return angularVelocity; }
    public PhysicsShape shape() { return shape; }
    public MotionType motionType() { return motionType; }
    public int objectLayer() { return objectLayer; }
    public float mass() { return mass; }
    public float friction() { return friction; }
    public float restitution() { return restitution; }
    public float linearDamping() { return linearDamping; }
    public float angularDamping() { return angularDamping; }
    public float gravityFactor() { return gravityFactor; }
    public boolean useCcd() { return useCcd; }
    public boolean entityCollidable() { return entityCollidable; }
    public BuoyancyConfig buoyancy() { return buoyancy; }
    public boolean persistent() { return persistent; }
    public boolean syncToClient() { return syncToClient; }
    public BlockState visualBlock() { return visualBlock; }
    @Nullable
    public RagdollVisual ragdollVisual() { return ragdollVisual; }
    public PhysicsBodyBehavior behavior() { return behavior != null ? behavior : PhysicsBodyBehavior.getDefault(); }
    public int collisionGroupId() { return collisionGroupId; }
    public int collisionSubGroupId() { return collisionSubGroupId; }

    public static final class Builder {
        private final PhysicsShape shape;
        private Vec3 position;
        private Quaternionf rotation = new Quaternionf();
        private Vec3 linearVelocity = Vec3.ZERO;
        private Vec3 angularVelocity = Vec3.ZERO;
        private MotionType motionType = MotionType.DYNAMIC;
        private int objectLayer = PhysicsLayers.DYNAMIC;
        private float mass = 10.0f;
        private float friction = 0.5f;
        private float restitution = 0.2f;
        private float linearDamping = 0.05f;
        private float angularDamping = 0.05f;
        private float gravityFactor = 1.0f;
        private boolean useCcd = false;
        private boolean entityCollidable = true;
        private BuoyancyConfig buoyancy = BuoyancyConfig.DEFAULT;
        private boolean persistent = false;
        private boolean syncToClient = true;
        private BlockState visualBlock = Blocks.AIR.defaultBlockState();
        @Nullable
        private RagdollVisual ragdollVisual = null;
        private PhysicsBodyBehavior behavior = PhysicsBodyBehavior.getDefault();
        private int collisionGroupId = -1;
        private int collisionSubGroupId = 0;

        private Builder(PhysicsShape shape, Vec3 position) {
            this.shape = shape;
            this.position = position;
        }

        public Builder position(Vec3 position) { this.position = position; return this; }
        public Builder rotation(Quaternionf rotation) { this.rotation = new Quaternionf(rotation); return this; }
        public Builder linearVelocity(Vec3 linearVelocity) { this.linearVelocity = linearVelocity; return this; }
        public Builder angularVelocity(Vec3 angularVelocity) { this.angularVelocity = angularVelocity; return this; }
        public Builder motionType(MotionType motionType) {
            this.motionType = motionType;
            if (motionType == MotionType.STATIC && this.objectLayer == PhysicsLayers.DYNAMIC) {
                this.objectLayer = PhysicsLayers.STATIC_TERRAIN;
            }
            return this;
        }
        public Builder objectLayer(int objectLayer) { this.objectLayer = objectLayer; return this; }
        public Builder mass(float mass) { this.mass = mass; return this; }
        public Builder friction(float friction) { this.friction = friction; return this; }
        public Builder restitution(float restitution) { this.restitution = restitution; return this; }
        public Builder linearDamping(float linearDamping) { this.linearDamping = linearDamping; return this; }
        public Builder angularDamping(float angularDamping) { this.angularDamping = angularDamping; return this; }
        public Builder gravityFactor(float gravityFactor) { this.gravityFactor = gravityFactor; return this; }
        public Builder useCcd(boolean useCcd) { this.useCcd = useCcd; return this; }
        public Builder entityCollidable(boolean entityCollidable) { this.entityCollidable = entityCollidable; return this; }
        public Builder buoyancy(BuoyancyConfig buoyancy) { this.buoyancy = buoyancy; return this; }
        public Builder persistent(boolean persistent) { this.persistent = persistent; return this; }
        public Builder syncToClient(boolean syncToClient) { this.syncToClient = syncToClient; return this; }
        public Builder visualBlock(BlockState visualBlock) { this.visualBlock = visualBlock; return this; }
        public Builder ragdollVisual(@Nullable RagdollVisual ragdollVisual) { this.ragdollVisual = ragdollVisual; return this; }
        public Builder behavior(PhysicsBodyBehavior behavior) { this.behavior = behavior; return this; }
        public Builder collisionGroup(int groupId, int subGroupId) { this.collisionGroupId = groupId; this.collisionSubGroupId = subGroupId; return this; }

        public PhysicsBodyConfig build() {
            return new PhysicsBodyConfig(
                    position, rotation, linearVelocity, angularVelocity,
                    shape, motionType, objectLayer, mass, friction, restitution,
                    linearDamping, angularDamping, gravityFactor, useCcd,
                    entityCollidable, buoyancy, persistent, syncToClient,
                    visualBlock, ragdollVisual, behavior, collisionGroupId, collisionSubGroupId
            );
        }
    }
}
