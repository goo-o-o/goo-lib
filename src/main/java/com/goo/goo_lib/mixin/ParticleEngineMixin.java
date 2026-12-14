package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(ParticleEngine.class)
public class ParticleEngineMixin {

    @WrapOperation(
            method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"
            )
    )
    private void wrapParticleShaderBuffer(
            Particle particle, VertexConsumer buffer, Camera camera, float partialTicks, Operation<Void> original
    ) {
        if (!ShaderTargetRegistry.hasAnyParticleRegistrations()) {
            original.call(particle, buffer, camera, partialTicks);
            return;
        }
        List<ShaderEffect> effects = ShaderTargetRegistry.getParticleEffects(particle);
        if (effects.isEmpty()) {
            original.call(particle, buffer, camera, partialTicks);
            return;
        }
        VertexConsumer wrapped = ShaderRenderers.wrapParticleBufferDeferred(buffer, particle, effects);
        original.call(particle, wrapped, camera, partialTicks);
        ShaderManager.flushPendingOnly();
    }
}
