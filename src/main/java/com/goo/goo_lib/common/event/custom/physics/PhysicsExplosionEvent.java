package com.goo.goo_lib.common.event.custom.physics;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS} before an explosion
 * applies blast impulses to a dynamic {@link PhysicsBody}.
 * <p>
 * Cancelling skips applying the explosion impulse to this body.
 */
@Getter
public class PhysicsExplosionEvent extends Event implements ICancellableEvent {
    private final ServerLevel level;
    private final PhysicsWorld world;
    private final PhysicsBody body;
    private final Vec3 explosionCenter;
    private final float radius;
    @Setter
    private Vec3 impulse;
    @Setter
    private Vec3 angularImpulse;

    public PhysicsExplosionEvent(
            ServerLevel level,
            PhysicsWorld world,
            PhysicsBody body,
            Vec3 explosionCenter,
            float radius,
            Vec3 impulse,
            Vec3 angularImpulse
    ) {
        this.level = level;
        this.world = world;
        this.body = body;
        this.explosionCenter = explosionCenter;
        this.radius = radius;
        this.impulse = impulse;
        this.angularImpulse = angularImpulse;
    }
}
