package com.goo.goo_lib.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TripWireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(TripWireBlock.class)
public interface TripWireBlockAccessor {
    @Invoker("checkPressed")
    void goo_lib$invokeCheckPressed(Level level, BlockPos pos);
}
