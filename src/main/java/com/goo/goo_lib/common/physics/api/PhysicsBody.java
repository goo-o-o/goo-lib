package com.goo.goo_lib.common.physics.api;

import com.goo.goo_lib.common.physics.PhysicsCommand;
import com.goo.goo_lib.common.physics.PhysicsWorld;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Server-side handle for a rigid body managed by a {@link PhysicsWorld}.
 * All state getters read the latest published simulation snapshot; all mutators
 * enqueue thread-safe commands to the dedicated physics thread.
 */
public final class PhysicsBody {
    private final int id;
    private final UUID uuid;
    private final PhysicsWorld world;
    private final PhysicsBodyConfig config;

    private volatile Vec3 position;
    private volatile Quaternionf rotation;
    private volatile Vec3 linearVelocity;
    private volatile Vec3 angularVelocity;
    private volatile AABB worldBounds;
    private volatile boolean awake;
    private volatile boolean removed;

    public PhysicsBody(int id, UUID uuid, PhysicsWorld world, PhysicsBodyConfig config) {
        this.id = id;
        this.uuid = uuid;
        this.world = world;
        this.config = config;
        this.position = config.position();
        this.rotation = config.rotation();
        this.linearVelocity = config.linearVelocity();
        this.angularVelocity = config.angularVelocity();
        this.awake = config.motionType() != MotionType.STATIC;
        this.worldBounds = computeApproxBounds(config.position(), config.shape().approximateHalfExtents());
    }

    public int getId() { return id; }
    public UUID getUuid() { return uuid; }
    public PhysicsWorld getWorld() { return world; }
    public PhysicsBodyConfig getConfig() { return config; }

    public Vec3 getPosition() { return position; }
    public Quaternionf getRotation() { return new Quaternionf(rotation); }
    public Vec3 getLinearVelocity() { return linearVelocity; }
    public Vec3 getAngularVelocity() { return angularVelocity; }
    public AABB getWorldBounds() { return worldBounds; }
    public boolean isAwake() { return awake; }
    public boolean isRemoved() { return removed; }

    public void updateFromSnapshot(Vec3 pos, Quaternionf rot, Vec3 linVel, Vec3 angVel, AABB bounds, boolean awake) {
        this.position = pos;
        this.rotation = rot;
        this.linearVelocity = linVel;
        this.angularVelocity = angVel;
        this.worldBounds = bounds;
        this.awake = awake;
    }

    public void markRemoved() {
        this.removed = true;
        this.awake = false;
    }

    public void applyForce(Vec3 force) {
        if (!removed) world.enqueue(new PhysicsCommand.ApplyForce(id, force));
    }

    public void applyImpulse(Vec3 impulse) {
        if (!removed) world.enqueue(new PhysicsCommand.ApplyImpulse(id, impulse));
    }

    public void applyImpulseAtPoint(Vec3 impulse, Vec3 worldPoint) {
        if (!removed) world.enqueue(new PhysicsCommand.ApplyImpulseAtPoint(id, impulse, worldPoint));
    }

    public void applyTorque(Vec3 torque) {
        if (!removed) world.enqueue(new PhysicsCommand.ApplyTorque(id, torque));
    }

    public void applyAngularImpulse(Vec3 impulse) {
        if (!removed) world.enqueue(new PhysicsCommand.ApplyAngularImpulse(id, impulse));
    }

    public void setPosition(Vec3 pos, boolean activate) {
        if (!removed) world.enqueue(new PhysicsCommand.SetBodyTransform(id, pos, null, activate));
    }

    public void setRotation(Quaternionf rot, boolean activate) {
        if (!removed) world.enqueue(new PhysicsCommand.SetBodyTransform(id, null, new Quaternionf(rot), activate));
    }

    public void setLinearVelocity(Vec3 vel) {
        if (!removed) world.enqueue(new PhysicsCommand.SetLinearVelocity(id, vel));
    }

    public void setAngularVelocity(Vec3 vel) {
        if (!removed) world.enqueue(new PhysicsCommand.SetAngularVelocity(id, vel));
    }

    public void setMotionType(MotionType motionType, boolean activate) {
        if (!removed) world.enqueue(new PhysicsCommand.SetMotionType(id, motionType, activate));
    }

    public void activate() {
        if (!removed) world.enqueue(new PhysicsCommand.ActivateBody(id));
    }

    /**
     * Launches this body toward {@code target} at the specified {@code speed} (m/s).
     */
    public void launchToward(Vec3 target, double speed) {
        if (removed) return;
        Vec3 dir = target.subtract(position);
        double len = dir.length();
        if (len < 1e-6) return;
        activate();
        setLinearVelocity(dir.scale(speed / len));
    }

    /**
     * Applies a mass-scaled knockback impulse along {@code direction} with {@code strength} (m/s).
     */
    public void applyKnockback(Vec3 direction, double strength) {
        if (removed) return;
        double len = direction.length();
        if (len < 1e-6) return;
        activate();
        applyImpulse(direction.scale((strength / len) * config.mass()));
    }

    public void remove() {
        world.removeBody(id);
    }

    public PhysicsBodyConfig snapshotConfig() {
        return config.withTransform(position, rotation, linearVelocity, angularVelocity);
    }

    private static AABB computeApproxBounds(Vec3 pos, Vector3f half) {
        float max = Math.max(half.x, Math.max(half.y, half.z));
        return new AABB(pos.x - max, pos.y - max, pos.z - max, pos.x + max, pos.y + max, pos.z + max);
    }
}
