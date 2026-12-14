package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(AbstractWidget.class)
public abstract class AbstractWidgetMixin {

    @Unique
    private static boolean gooLib$inWidgetEffect = false;

    @WrapOperation(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/AbstractWidget;renderWidget(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"
            )
    )
    private void wrapWidgetShaderEffects(
            AbstractWidget widget, GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, Operation<Void> original
    ) {
        if (gooLib$inWidgetEffect || !ShaderTargetRegistry.hasAnyWidgetRegistrations()) {
            original.call(widget, guiGraphics, mouseX, mouseY, partialTick);
            return;
        }
        List<ShaderEffect> effects = ShaderTargetRegistry.getWidgetEffects(widget);
        if (effects.isEmpty()) {
            original.call(widget, guiGraphics, mouseX, mouseY, partialTick);
            return;
        }
        gooLib$inWidgetEffect = true;
        try {
            ShaderRenderers.renderGuiWithEffects(guiGraphics, effects, () -> original.call(widget, guiGraphics, mouseX, mouseY, partialTick));
        } finally {
            gooLib$inWidgetEffect = false;
        }
    }
}
