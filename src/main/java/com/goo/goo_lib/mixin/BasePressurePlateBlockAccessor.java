package com.goo.goo_lib.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BasePressurePlateBlock.class)
public interface BasePressurePlateBlockAccessor {
    @Invoker("checkPressed")
    void goo_lib$invokeCheckPressed(@Nullable Entity entity, Level level, BlockPos pos, BlockState state, int currentSignal);

    @Invoker("getSignalForState")
    int goo_lib$invokeGetSignalForState(BlockState state);
}
