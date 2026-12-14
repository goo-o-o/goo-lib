package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.runtime.RenderContext;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(Screen.class)
public abstract class ScreenMixin {

    @Unique
    private static boolean gooLib$inScreenEffect = false;

    @WrapOperation(
            method = "renderWithTooltip",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"
            )
    )
    private void wrapScreenShaderEffects(
            Screen screen, GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, Operation<Void> original
    ) {
        if (gooLib$inScreenEffect || !ShaderTargetRegistry.hasAnyScreenRegistrations()) {
            original.call(screen, guiGraphics, mouseX, mouseY, partialTick);
            return;
        }
        List<ShaderEffect> effects = ShaderTargetRegistry.getScreenEffects(screen);
        if (effects.isEmpty()) {
            original.call(screen, guiGraphics, mouseX, mouseY, partialTick);
            return;
        }
        gooLib$inScreenEffect = true;
        try {
            ShaderRenderers.renderGuiWithEffects(guiGraphics, effects, () -> original.call(screen, guiGraphics, mouseX, mouseY, partialTick));
        } finally {
            gooLib$inScreenEffect = false;
        }
    }

    @Inject(method = "renderBlurredBackground", at = @At("RETURN"))
    private void restoreActiveGuiFboAfterVanillaBlur(float partialTick, CallbackInfo ci) {
        RenderTarget activeTarget = RenderContext.getActiveGuiRenderTarget();
        if (activeTarget != null) {
            activeTarget.bindWrite(false);
        }
    }
}
