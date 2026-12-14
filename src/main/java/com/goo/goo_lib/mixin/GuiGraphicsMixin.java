package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.api.ShaderFilter;
import com.goo.goo_lib.client.shader.runtime.RenderContext;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsMixin {

    @Inject(
            method = "fill(Lnet/minecraft/client/renderer/RenderType;IIIIII)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void interceptGuiFill(RenderType renderType, int minX, int minY, int maxX, int maxY, int z, int color, CallbackInfo ci) {
        ShaderEffect effect = RenderContext.getActiveGuiEffect();
        if (effect == null) return;

        ShaderFilter.QuadContext ctx = new ShaderFilter.QuadContext(
                renderType, null, null, null, 0.0F, 1.0F, 0.0F, 1.0F, Direction.SOUTH, null, null, List.of()
        );
        if (!effect.getFilter().test(ctx)) return;

        if (effect.getMode() == ShaderEffect.RenderMode.REPLACE) ci.cancel();
        ShaderRenderers.fillGuiQuad((GuiGraphics) (Object) this, effect, minX, minY, maxX, maxY, z, color);
    }

    @Inject(
            method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void interceptInnerBlitUntinted(
            ResourceLocation atlasLocation, int x1, int x2, int y1, int y2, int blitOffset,
            float minU, float maxU, float minV, float maxV, CallbackInfo ci
    ) {
        ShaderEffect effect = RenderContext.getActiveGuiEffect();
        if (effect != null) {
            handleShadedBlit(effect, atlasLocation, x1, x2, y1, y2, blitOffset, minU, maxU, minV, maxV, 1.0F, 1.0F, 1.0F, 1.0F, ci);
        }
    }

    @Inject(
            method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFFFFFF)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void interceptInnerBlitTinted(
            ResourceLocation atlasLocation, int x1, int x2, int y1, int y2, int blitOffset,
            float minU, float maxU, float minV, float maxV,
            float red, float green, float blue, float alpha, CallbackInfo ci
    ) {
        ShaderEffect effect = RenderContext.getActiveGuiEffect();
        if (effect != null) {
            handleShadedBlit(effect, atlasLocation, x1, x2, y1, y2, blitOffset, minU, maxU, minV, maxV, red, green, blue, alpha, ci);
        }
    }

    private void handleShadedBlit(
            ShaderEffect effect, ResourceLocation atlasLocation,
            int x1, int x2, int y1, int y2, int z,
            float minU, float maxU, float minV, float maxV,
            float red, float green, float blue, float alpha, CallbackInfo ci
    ) {
        ShaderFilter.QuadContext ctx = new ShaderFilter.QuadContext(
                null, atlasLocation, null, null,
                Math.min(minU, maxU), Math.max(minU, maxU), Math.min(minV, maxV), Math.max(minV, maxV), Direction.SOUTH,
                null, null, List.of()
        );
        if (!effect.getFilter().test(ctx)) return;
        if (effect.getMode() == ShaderEffect.RenderMode.REPLACE) ci.cancel();

        int argb = FastColor.ARGB32.colorFromFloat(alpha, red, green, blue);
        ShaderRenderers.blitGuiQuad((GuiGraphics) (Object) this, effect, atlasLocation, x1, y1, x2, y2, z, minU, minV, maxU, maxV, argb);
    }
}
