package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.registry.GLRenderTypes;
import com.goo.goo_lib.client.render.model.InflatedBakedModel;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.runtime.RenderContext;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.goo.goo_lib.client.shader.runtime.ShaderVertexConsumer;
import com.goo.goo_lib.util.ItemOutlineUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Shadow
    public abstract void renderModelLists(BakedModel model, ItemStack stack, int combinedLight, int combinedOverlay, PoseStack poseStack, VertexConsumer buffer);

    @ModifyVariable(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private MultiBufferSource wrapItemShaderBuffer(
            MultiBufferSource bufferSource, ItemStack itemStack, ItemDisplayContext displayContext,
            boolean leftHand, PoseStack poseStack, MultiBufferSource originalBuffer,
            int combinedLight, int combinedOverlay, BakedModel model
    ) {
        if (bufferSource instanceof ShaderVertexConsumer.BufferSource || itemStack.isEmpty()) {
            return bufferSource;
        }
        ShaderEffect activeGuiEffect = RenderContext.getActiveGuiEffect();
        List<ShaderEffect> registeredEffects = ShaderTargetRegistry.hasAnyItemRegistrations()
                ? ShaderTargetRegistry.getItemEffects(itemStack)
                : List.of();

        if (activeGuiEffect == null && registeredEffects.isEmpty()) {
            return bufferSource;
        }

        RenderSpace space = displayContext == ItemDisplayContext.GUI ? RenderSpace.GUI : RenderContext.currentSpace();
        if (activeGuiEffect == null) {
            return ShaderRenderers.wrap(bufferSource, registeredEffects, space);
        }
        if (registeredEffects.isEmpty()) {
            return ShaderRenderers.wrap(bufferSource, activeGuiEffect, RenderSpace.GUI);
        }
        List<ShaderEffect> combined = new ArrayList<>(registeredEffects.size() + 1);
        combined.addAll(registeredEffects);
        combined.add(activeGuiEffect.renderSpace(RenderSpace.GUI));
        return ShaderRenderers.wrap(bufferSource, combined, space);
    }

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/model/BakedModel;getRenderPasses(Lnet/minecraft/world/item/ItemStack;Z)Ljava/util/List;")
    )
    private void renderAndBakeOutlineFirst(
            ItemStack itemStack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource bufferSource, int combinedLight,
            int combinedOverlay, BakedModel p_model, CallbackInfo ci
    ) {
        if (p_model instanceof InflatedBakedModel inflatedModel && !itemStack.isEmpty()) {
            float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaTicks();
            RenderType outlineRenderType = GLRenderTypes.itemOutline(ItemOutlineUtil.getColorComponents(itemStack, partialTick));

            this.renderModelLists(inflatedModel, itemStack, combinedLight, combinedOverlay, poseStack, bufferSource.getBuffer(outlineRenderType));
            if (bufferSource instanceof MultiBufferSource.BufferSource batchedSource) {
                batchedSource.endBatch(outlineRenderType);
            }
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("RETURN")
    )
    private void flushItemShaderBuffer(
            ItemStack itemStack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource bufferSource, int combinedLight,
            int combinedOverlay, BakedModel model, CallbackInfo ci
    ) {
        if (bufferSource instanceof ShaderVertexConsumer.BufferSource) {
            ShaderManager.flushPendingOnly();
        }
    }
}
