package com.goo.goo_lib.common.event.custom.physics;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS} before an impact sound
 * is played for a {@link PhysicsBody} collision.
 * <p>
 * Cancelling suppresses the sound; listeners can also customize {@code soundEvent},
 * {@code volume}, and {@code pitch}.
 */
@Getter
public class PhysicsImpactSoundEvent extends Event implements ICancellableEvent {
    private final ServerLevel level;
    private final PhysicsWorld world;
    private final PhysicsBody body;
    @Setter
    private SoundEvent soundEvent;
    @Setter
    private float volume;
    @Setter
    private float pitch;
    private final double impactSpeed;

    public PhysicsImpactSoundEvent(
            ServerLevel level,
            PhysicsWorld world,
            PhysicsBody body,
            SoundEvent soundEvent,
            float volume,
            float pitch,
            double impactSpeed
    ) {
        this.level = level;
        this.world = world;
        this.body = body;
        this.soundEvent = soundEvent;
        this.volume = volume;
        this.pitch = pitch;
        this.impactSpeed = impactSpeed;
    }
}
