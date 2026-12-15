package com.goo.goo_lib.mixin;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.PhysicsWorldManager;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(TripWireBlock.class)
public abstract class TripWireBlockMixin {
    @ModifyVariable(
            method = "checkPressed(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"
            ),
            ordinal = 1
    )
    private boolean goo_lib$includePhysicsTripwire(boolean flag1, Level level, BlockPos pos) {
        if (flag1 || level.isClientSide() || !CommonConfig.ENABLE_REDSTONE_TRIGGERS.get()) {
            return flag1;
        }
        PhysicsWorld world = PhysicsWorldManager.get(level);
        if (world == null) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        AABB wireBox = new AABB(
                pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1.0, pos.getY() + 0.5, pos.getZ() + 1.0
        );
        for (PhysicsBody body : world.getBodiesInBox(wireBox)) {
            if (body.getConfig().behavior().canTriggerTripwire(state, body)) {
                return true;
            }
        }
        return false;
    }
}
