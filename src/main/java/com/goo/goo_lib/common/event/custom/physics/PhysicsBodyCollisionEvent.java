package com.goo.goo_lib.common.event.custom.physics;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import lombok.Getter;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import org.jetbrains.annotations.Nullable;

/**
 * Fired on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS} on the main server thread
 * when a new rigid-body contact is detected during a simulation step.
 */
@Getter
public class PhysicsBodyCollisionEvent extends Event {
    private final PhysicsWorld world;
    private final PhysicsBody bodyA;
    @Nullable
    private final PhysicsBody bodyB;
    private final Vec3 contactPoint;
    private final Vec3 contactNormal;
    private final double impactSpeed;
    private final float penetrationDepth;

    public PhysicsBodyCollisionEvent(
            PhysicsWorld world,
            PhysicsBody bodyA,
            @Nullable PhysicsBody bodyB,
            Vec3 contactPoint,
            Vec3 contactNormal,
            double impactSpeed,
            float penetrationDepth
    ) {
        this.world = world;
        this.bodyA = bodyA;
        this.bodyB = bodyB;
        this.contactPoint = contactPoint;
        this.contactNormal = contactNormal;
        this.impactSpeed = impactSpeed;
        this.penetrationDepth = penetrationDepth;
    }

    /**
     * @return {@code true} if {@code bodyA} collided with static terrain rather than another {@link PhysicsBody}.
     */
    public boolean isTerrainContact() {
        return bodyB == null;
    }
}
