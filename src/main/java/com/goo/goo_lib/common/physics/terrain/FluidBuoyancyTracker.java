package com.goo.goo_lib.common.physics.terrain;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.physics.PhysicsCommand;
import com.goo.goo_lib.common.physics.PhysicsThread;
import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Samples {@link FluidState} on the server thread for awake dynamic bodies with buoyancy enabled
 * and sends fluid surface planes + flow vectors to {@link PhysicsThread}.
 */
public final class FluidBuoyancyTracker {
    private final PhysicsThread physicsThread;

    public FluidBuoyancyTracker(PhysicsThread physicsThread) {
        this.physicsThread = physicsThread;
    }

    public void update(ServerLevel level, Collection<PhysicsBody> bodies) {
        Map<Integer, PhysicsCommand.FluidSample> samples = new HashMap<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (PhysicsBody body : bodies) {
            if (body.isRemoved()
                    || !body.isAwake()
                    || body.getConfig().motionType() != MotionType.DYNAMIC
                    || !body.getConfig().buoyancy().enabled()) {
                continue;
            }

            AABB bounds = body.getWorldBounds();
            int minX = (int) Math.floor(body.getPosition().x);
            int minZ = (int) Math.floor(body.getPosition().z);
            int minY = (int) Math.floor(bounds.minY);
            int maxY = (int) Math.floor(bounds.maxY) + 1;

            double highestSurfaceY = Double.NEGATIVE_INFINITY;
            Vec3 flow = Vec3.ZERO;
            float bubbleAccel = 0.0f;
            boolean checkBubbles = CommonConfig.ENABLE_BUBBLE_COLUMNS.get();

            for (int y = maxY; y >= minY; y--) {
                cursor.set(minX, y, minZ);
                if (!level.isLoaded(cursor)) continue;
                if (checkBubbles && bubbleAccel == 0.0f) {
                    BlockState bs = level.getBlockState(cursor);
                    if (bs.is(Blocks.BUBBLE_COLUMN)) {
                        bubbleAccel = bs.getValue(BubbleColumnBlock.DRAG_DOWN)
                                ? -CommonConfig.BUBBLE_COLUMN_DOWN_FORCE.get().floatValue()
                                : CommonConfig.BUBBLE_COLUMN_UP_FORCE.get().floatValue();
                    }
                }
                FluidState fluid = level.getFluidState(cursor);
                if (!fluid.isEmpty()) {
                    double surfaceY = y + fluid.getHeight(level, cursor);
                    if (surfaceY > highestSurfaceY) {
                        highestSurfaceY = surfaceY;
                        flow = fluid.getFlow(level, cursor).scale(4.0);
                    }
                    break;
                }
            }

            if (highestSurfaceY > bounds.minY || bubbleAccel != 0.0f) {
                double effectiveSurface = highestSurfaceY > bounds.minY ? highestSurfaceY : bounds.minY;
                samples.put(body.getId(), new PhysicsCommand.FluidSample(effectiveSurface, flow, bubbleAccel));
            }
        }

        physicsThread.enqueue(new PhysicsCommand.UpdateFluidSamples(samples));
    }
}
