package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.runtime.RenderContext;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.goo.goo_lib.client.shader.runtime.ShaderVertexConsumer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {

    @WrapOperation(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
            )
    )
    private <E extends Entity> void wrapEntityShaderBuffer(
            EntityRenderer<E> renderer, E entity, float entityYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight, Operation<Void> original
    ) {
        if (!ShaderTargetRegistry.hasAnyEntityRegistrations() || buffer instanceof ShaderVertexConsumer.BufferSource) {
            original.call(renderer, entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
            return;
        }
        List<ShaderEffect> effects = ShaderTargetRegistry.getEntityEffects(entity);
        if (effects.isEmpty()) {
            original.call(renderer, entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
            return;
        }
        RenderSpace space = RenderContext.currentSpace();
        MultiBufferSource wrapped = ShaderRenderers.wrap(buffer, effects, space);
        original.call(renderer, entity, entityYaw, partialTicks, poseStack, wrapped, packedLight);
        ShaderManager.flushPendingOnly();
    }
}
