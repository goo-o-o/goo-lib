package com.goo.goo_lib.common.physics.entity;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.PhysicsWorldManager;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import com.goo.goo_lib.common.physics.api.PhysicsBodyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsShape;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Optional {@link Entity} wrapper bound to a {@link PhysicsBody} with automatic NBT persistence
 * and position synchronization for vanilla targeting, commands, and interaction.
 */
public class PhysicsEntity extends Entity {
    private static final String KEY_BODY_CONFIG = "PhysicsBodyConfig";

    @Nullable
    private PhysicsBody physicsBody;
    @Nullable
    private PhysicsBodyConfig pendingConfig;

    public PhysicsEntity(EntityType<? extends PhysicsEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public PhysicsEntity(EntityType<? extends PhysicsEntity> type, Level level, PhysicsBodyConfig config) {
        this(type, level);
        this.pendingConfig = config;
        this.setPos(config.position());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide() && physicsBody == null) {
            PhysicsWorld world = PhysicsWorldManager.get(level());
            if (world != null) {
                PhysicsBodyConfig cfg = pendingConfig != null
                        ? pendingConfig
                        : PhysicsBodyConfig.builder(PhysicsShape.box(0.5f, 0.5f, 0.5f), position()).build();
                // PhysicsEntity handles its own NBT persistence; keep SavedData persistence false unless overridden
                this.physicsBody = world.createBody(cfg.toBuilder().persistent(false).build());
                this.pendingConfig = null;
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && physicsBody != null) {
            if (physicsBody.isRemoved()) {
                discard();
                return;
            }
            Vec3 pos = physicsBody.getPosition();
            setPos(pos.x, pos.y, pos.z);
            setDeltaMovement(physicsBody.getLinearVelocity().scale(0.05));
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!level().isClientSide() && physicsBody != null && !physicsBody.isRemoved()) {
            physicsBody.remove();
        }
    }

    @Nullable
    public PhysicsBody getPhysicsBody() {
        return physicsBody;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains(KEY_BODY_CONFIG)) {
            PhysicsBodyConfig.CODEC.parse(NbtOps.INSTANCE, tag.get(KEY_BODY_CONFIG))
                    .resultOrPartial(err -> GooLib.LOGGER.warn("Failed to read PhysicsEntity config: {}", err))
                    .ifPresent(cfg -> this.pendingConfig = cfg);
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        PhysicsBodyConfig cfg = physicsBody != null ? physicsBody.snapshotConfig() : pendingConfig;
        if (cfg != null) {
            PhysicsBodyConfig.CODEC.encodeStart(NbtOps.INSTANCE, cfg)
                    .resultOrPartial(err -> GooLib.LOGGER.warn("Failed to write PhysicsEntity config: {}", err))
                    .ifPresent(nbt -> tag.put(KEY_BODY_CONFIG, nbt));
        }
    }
}
