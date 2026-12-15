package com.goo.goo_lib.common.event.custom.physics;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS} before a fast/heavy
 * {@link PhysicsBody} breaks a terrain block due to kinetic energy.
 * <p>
 * Cancelling prevents the block from being broken. Listeners may also adjust
 * {@link #setRequiredEnergy(double)} or {@link #setDropItems(boolean)}.
 */
@Getter
public class PhysicsBlockBreakEvent extends Event implements ICancellableEvent {
    private final ServerLevel level;
    private final PhysicsWorld world;
    private final PhysicsBody body;
    private final BlockPos blockPos;
    private final BlockState blockState;
    private final double kineticEnergy;
    @Setter
    private double requiredEnergy;
    @Setter
    private boolean dropItems;

    public PhysicsBlockBreakEvent(
            ServerLevel level,
            PhysicsWorld world,
            PhysicsBody body,
            BlockPos blockPos,
            BlockState blockState,
            double kineticEnergy,
            double requiredEnergy,
            boolean dropItems
    ) {
        this.level = level;
        this.world = world;
        this.body = body;
        this.blockPos = blockPos;
        this.blockState = blockState;
        this.kineticEnergy = kineticEnergy;
        this.requiredEnergy = requiredEnergy;
        this.dropItems = dropItems;
    }
}
