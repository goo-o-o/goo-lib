package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.runtime.ModelPartContext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

@Mixin(ModelPart.class)
public class ModelPartMixin {

    @Inject(method = "<init>", at = @At("TAIL"))
    private void registerChildPartNames(List<ModelPart.Cube> cubes, Map<String, ModelPart> children, CallbackInfo ci) {
        if (children != null && !children.isEmpty()) {
            for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
                ModelPartContext.registerChildName(entry.getValue(), entry.getKey());
            }
        }
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            at = @At("HEAD")
    )
    private void pushModelPart(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay, int color, CallbackInfo ci) {
        ModelPartContext.push((ModelPart) (Object) this);
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            at = @At("RETURN")
    )
    private void popModelPart(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay, int color, CallbackInfo ci) {
        ModelPartContext.pop();
    }
}
