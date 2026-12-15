package com.goo.goo_lib.common.physics.terrain;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import com.goo.goo_lib.mixin.BasePressurePlateBlockAccessor;
import com.goo.goo_lib.mixin.TripWireBlockAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Directly invokes {@code checkPressed} on {@link BasePressurePlateBlock} and {@link TripWireBlock}
 * positions when {@link PhysicsBody} objects enter or leave them.
 */
public final class RedstoneTriggerManager {
    private final Set<BlockPos> activePositions = new HashSet<>();

    public void update(ServerLevel level, Collection<PhysicsBody> bodies) {
        if (!CommonConfig.ENABLE_REDSTONE_TRIGGERS.get()) {
            activePositions.clear();
            return;
        }

        Set<BlockPos> currentPositions = new HashSet<>();
        for (PhysicsBody body : bodies) {
            if (body.isRemoved() || body.getConfig().motionType() != MotionType.DYNAMIC) {
                continue;
            }
            AABB box = body.getWorldBounds().inflate(0.05);
            int minX = (int) Math.floor(box.minX);
            int minY = (int) Math.floor(box.minY);
            int minZ = (int) Math.floor(box.minZ);
            int maxX = (int) Math.floor(box.maxX);
            int maxY = (int) Math.floor(box.maxY);
            int maxZ = (int) Math.floor(box.maxZ);

            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        cursor.set(x, y, z);
                        if (!level.isLoaded(cursor)) continue;
                        BlockState state = level.getBlockState(cursor);
                        if (state.getBlock() instanceof BasePressurePlateBlock plate) {
                            BlockPos immutable = cursor.immutable();
                            if (currentPositions.add(immutable)) {
                                BasePressurePlateBlockAccessor acc = (BasePressurePlateBlockAccessor) plate;
                                int currentSignal = acc.goo_lib$invokeGetSignalForState(state);
                                // Activate immediately if unpressed, or keep updated while weighted bodies move
                                if (currentSignal == 0 || body.isAwake() || !activePositions.contains(immutable)) {
                                    acc.goo_lib$invokeCheckPressed(null, level, immutable, state, currentSignal);
                                }
                            }
                        } else if (state.getBlock() instanceof TripWireBlock wire) {
                            BlockPos immutable = cursor.immutable();
                            if (currentPositions.add(immutable)) {
                                if (!state.getValue(TripWireBlock.POWERED) || !activePositions.contains(immutable)) {
                                    ((TripWireBlockAccessor) wire).goo_lib$invokeCheckPressed(level, immutable);
                                }
                            }
                        }
                    }
                }
            }
        }

        // Update positions that physics bodies just left
        for (BlockPos prev : activePositions) {
            if (!currentPositions.contains(prev) && level.isLoaded(prev)) {
                BlockState state = level.getBlockState(prev);
                if (state.getBlock() instanceof BasePressurePlateBlock plate) {
                    BasePressurePlateBlockAccessor acc = (BasePressurePlateBlockAccessor) plate;
                    acc.goo_lib$invokeCheckPressed(null, level, prev, state, acc.goo_lib$invokeGetSignalForState(state));
                } else if (state.getBlock() instanceof TripWireBlock wire) {
                    ((TripWireBlockAccessor) wire).goo_lib$invokeCheckPressed(level, prev);
                }
            }
        }
        activePositions.clear();
        activePositions.addAll(currentPositions);
    }
}
