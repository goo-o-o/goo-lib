package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.goo.goo_lib.client.shader.runtime.ShaderVertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(BlockEntityRenderDispatcher.class)
public class BlockEntityRenderDispatcherMixin {

    @ModifyVariable(
            method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private MultiBufferSource wrapBlockEntityShaderBuffer(
            MultiBufferSource bufferSource, BlockEntity blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource originalBuffer
    ) {
        if (!ShaderTargetRegistry.hasAnyBlockEntityRegistrations() || bufferSource instanceof ShaderVertexConsumer.BufferSource) {
            return bufferSource;
        }
        List<ShaderEffect> effects = ShaderTargetRegistry.getBlockEntityEffects(blockEntity);
        if (effects.isEmpty()) {
            return bufferSource;
        }
        return ShaderRenderers.wrap(bufferSource, effects, RenderSpace.WORLD);
    }

    @Inject(
            method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("RETURN")
    )
    private void flushBlockEntityShaderBuffer(
            BlockEntity blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, CallbackInfo ci
    ) {
        if (bufferSource instanceof ShaderVertexConsumer.BufferSource) {
            ShaderManager.flushPendingOnly();
        }
    }
}
