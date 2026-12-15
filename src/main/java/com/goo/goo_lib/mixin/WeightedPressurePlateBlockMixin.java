package com.goo.goo_lib.mixin;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.physics.PhysicsWorld;
import com.goo.goo_lib.common.physics.PhysicsWorldManager;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeightedPressurePlateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(WeightedPressurePlateBlock.class)
public abstract class WeightedPressurePlateBlockMixin {
    @ModifyReturnValue(method = "getSignalStrength", at = @At("RETURN"))
    private int goo_lib$checkWeightedPhysicsBodies(int original, Level level, BlockPos pos) {
        if (level.isClientSide() || !CommonConfig.ENABLE_REDSTONE_TRIGGERS.get()) {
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
        List<PhysicsBody> bodies = world.getBodiesInBox(plateBox);
        if (bodies.isEmpty()) {
            return original;
        }
        BlockState state = level.getBlockState(pos);
        double totalWeight = 0.0;
        for (PhysicsBody body : bodies) {
            totalWeight += Math.max(0.0f, body.getConfig().behavior().getWeightedPlateWeight(state, body));
        }
        if (totalWeight <= 0.0) {
            return original;
        }
        double massPerSignal = state.is(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE)
                ? CommonConfig.WEIGHTED_PLATE_LIGHT_MASS_PER_SIGNAL.get()
                : CommonConfig.WEIGHTED_PLATE_HEAVY_MASS_PER_SIGNAL.get();
        int physicsSignal = Mth.clamp((int) Math.ceil(totalWeight / Math.max(0.1, massPerSignal)), 1, 15);
        return Math.max(original, physicsSignal);
    }
}
