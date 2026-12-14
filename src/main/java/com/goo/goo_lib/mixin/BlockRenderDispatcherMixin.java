package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.goo.goo_lib.client.shader.runtime.ShaderVertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(BlockRenderDispatcher.class)
public class BlockRenderDispatcherMixin {

    @ModifyVariable(
            method = "renderSingleBlock(Lnet/minecraft/world/level/block/state/BlockState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/neoforged/neoforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private MultiBufferSource wrapBlockShaderBuffer(
            MultiBufferSource bufferSource, BlockState state, PoseStack poseStack,
            MultiBufferSource originalBuffer, int packedLight, int packedOverlay,
            ModelData modelData, RenderType renderType
    ) {
        if (!ShaderTargetRegistry.hasAnyBlockRegistrations() || bufferSource instanceof ShaderVertexConsumer.BufferSource) {
            return bufferSource;
        }
        List<ShaderEffect> effects = ShaderTargetRegistry.getBlockEffects(state);
        if (effects.isEmpty()) return bufferSource;

        return ShaderRenderers.wrap(bufferSource, effects, RenderSpace.WORLD);
    }

    @Inject(
            method = "renderSingleBlock(Lnet/minecraft/world/level/block/state/BlockState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/neoforged/neoforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
            at = @At("RETURN")
    )
    private void flushBlockShaderBuffer(
            BlockState state, PoseStack poseStack, MultiBufferSource bufferSource,
            int packedLight, int packedOverlay, ModelData modelData, RenderType renderType, CallbackInfo ci
    ) {
        if (bufferSource instanceof ShaderVertexConsumer.BufferSource) {
            ShaderManager.flushPendingOnly();
        }
    }
}
