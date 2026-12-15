package com.goo.goo_lib.mixin;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.PhysicsWorldManager;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PressurePlateBlock.class)
public abstract class PressurePlateBlockMixin {
    @ModifyReturnValue(method = "getSignalStrength", at = @At("RETURN"))
    private int goo_lib$checkPhysicsBodies(int original, Level level, BlockPos pos) {
        if (original > 0 || level.isClientSide() || !CommonConfig.ENABLE_REDSTONE_TRIGGERS.get()) {
            return original;
        }
        PhysicsWorld world = PhysicsWorldManager.get(level);
        if (world == null) {
            return original;
        }
        AABB plateBox = new AABB(
                pos.getX() + 0.0625, pos.getY(), pos.getZ() + 0.0625,
                pos.getX() + 0.9375, pos.getY() + 0.25, pos.getZ() + 0.9375
        );
        BlockState state = level.getBlockState(pos);
        for (PhysicsBody body : world.getBodiesInBox(plateBox)) {
            if (body.getConfig().behavior().canPressPressurePlate(state, body)) {
                return 15;
            }
        }
        return original;
    }
}
