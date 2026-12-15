package com.goo.goo_lib.mixin;

import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.PhysicsWorldManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @Inject(method = "onBlockStateChange", at = @At("TAIL"))
    private void goo_lib$onBlockStateChange(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        PhysicsWorld world = PhysicsWorldManager.get((ServerLevel) (Object) this);
        if (world != null) {
            world.markBlockDirty(pos);
        }
    }
}
