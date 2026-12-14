package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.runtime.RenderContext;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.goo.goo_lib.client.shader.runtime.WorldBlockShaderCache;
import com.goo.goo_lib.util.lightning.LightningUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "initOutline", at = @At("TAIL"))
    private void onInitOutline(CallbackInfo ci) {
        ShaderManager.onResourceReload(this.minecraft.getResourceManager());
    }

    @Inject(method = "resize", at = @At("TAIL"))
    private void onResize(int x, int y, CallbackInfo ci) {
        ShaderManager.resize(x, y);
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void onSetLevel(@Nullable ClientLevel level, CallbackInfo ci) {
        WorldBlockShaderCache.clearWorldBlocks();
        LightningUtil.clear();
    }

    @Inject(method = "setBlockDirty(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V", at = @At("TAIL"))
    private void onSetBlockDirty(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        if (ShaderTargetRegistry.hasAnyBlockRegistrations()) {
            WorldBlockShaderCache.onBlockChanged(pos, newState);
        }
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void onRenderLevelStart(DeltaTracker deltaTracker, boolean renderBlockOutline, Camera camera, GameRenderer gameRenderer, LightTexture lightTexture, Matrix4f frustumMatrix, Matrix4f projectionMatrix, CallbackInfo ci) {
        RenderContext.beginWorld();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void onRenderLevelEnd(DeltaTracker deltaTracker, boolean renderBlockOutline, Camera camera, GameRenderer gameRenderer, LightTexture lightTexture, Matrix4f frustumMatrix, Matrix4f projectionMatrix, CallbackInfo ci) {
        RenderContext.endWorld();
    }

    @Inject(method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;",
                    shift = At.Shift.BEFORE
            ))
    private void onRenderLevelBeforeEntities(DeltaTracker deltaTracker, boolean renderBlockOutline, Camera camera, GameRenderer gameRenderer, LightTexture lightTexture, Matrix4f frustumMatrix, Matrix4f projectionMatrix, CallbackInfo ci) {
        ShaderManager.onFrameStart(this.minecraft.getMainRenderTarget());
    }
}
