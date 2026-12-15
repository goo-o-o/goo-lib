package com.goo.goo_lib.common.event.custom.physics;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Events fired on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS} when a player
 * starts or releases a raycast physics grab via {@link com.goo.goo_lib.common.physics.api.PhysicsGrabHelper}.
 */
@Getter
public abstract class PhysicsGrabEvent extends Event {
    private final Player player;
    private final PhysicsWorld world;
    private final PhysicsBody body;

    protected PhysicsGrabEvent(Player player, PhysicsWorld world, PhysicsBody body) {
        this.player = player;
        this.world = world;
        this.body = body;
    }

    /**
     * Fired before a player grabs a {@link PhysicsBody}. Cancelling prevents the grab.
     */
    @Getter
    public static class Start extends PhysicsGrabEvent implements ICancellableEvent {
        @Setter
        private double holdDistance;

        public Start(Player player, PhysicsWorld world, PhysicsBody body, double holdDistance) {
            super(player, world, body);
            this.holdDistance = holdDistance;
        }
    }

    /**
     * Fired before a player drops or throws a held {@link PhysicsBody}.
     * Cancelling keeps the body held; {@link #setThrowImpulse(double)} adjusts throw strength.
     */
    @Getter
    public static class Release extends PhysicsGrabEvent implements ICancellableEvent {
        @Setter
        private double throwImpulse;

        public Release(Player player, PhysicsWorld world, PhysicsBody body, double throwImpulse) {
            super(player, world, body);
            this.throwImpulse = throwImpulse;
        }
    }
}
