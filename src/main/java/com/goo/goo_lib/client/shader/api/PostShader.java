package com.goo.goo_lib.client.shader.api;

import com.goo.goo_lib.client.shader.runtime.RenderContext;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Self-contained post-processing shader contract.
 * <p>
 * Each subclass owns its own {@link net.minecraft.client.renderer.PostChain} location,
 * supported {@link RenderSpace}s, depth policy, buffer source, uniform configuration,
 * and blit strategy, keeping {@link ShaderManager} completely free of shader-specific logic.
 */
@OnlyIn(Dist.CLIENT)
@Getter
public abstract class PostShader {

    /**
     * Blending strategy used when compositing the processed post-effect target onto the main framebuffer.
     */
    public enum BlitMode {
        /** Additive blending ({@code ONE, ONE}), ideal for HDR bloom/glow. */
        ADDITIVE,
        /** Standard alpha blending ({@code SRC_ALPHA, 1 - SRC_ALPHA}). */
        TRANSLUCENT,
        /** Opaque fullscreen overwrite (used by full-screen effects like motion blur). */
        OPAQUE,
        /** Handled completely by a subclass override of {@link #blit(PostInstance, RenderTarget)}. */
        CUSTOM
    }

    private final ResourceLocation id;
    private final ResourceLocation postChainLocation;
    private final String inputTargetName;

    /**
     * Constructs a new {@code PostShader}.
     *
     * @param id                unique identifier for this post shader instance
     * @param postChainLocation resource location of the {@code PostChain} JSON definition
     * @param inputTargetName   name of the {@code PostChain} target that receives rendered geometry (e.g. {@code "input"} or {@code "final"})
     */
    protected PostShader(ResourceLocation id, ResourceLocation postChainLocation, String inputTargetName) {
        this.id = id;
        this.postChainLocation = postChainLocation;
        this.inputTargetName = inputTargetName != null ? inputTargetName : "final";
    }

    /**
     * Returns the set of {@link RenderSpace}s in which this shader should allocate {@link PostInstance}s.
     *
     * @return supported render spaces (defaults to {@code WORLD} and {@code GUI})
     */
    public Set<RenderSpace> supportedSpaces() {
        return EnumSet.of(RenderSpace.WORLD, RenderSpace.GUI);
    }

    /**
     * Returns the compositing {@link BlitMode} for the given {@link RenderSpace}.
     *
     * @param space the active render space
     * @return the blit mode to use when compositing onto the main framebuffer
     */
    public BlitMode blitMode(RenderSpace space) {
        return BlitMode.TRANSLUCENT;
    }

    /**
     * Returns the {@link RenderLevelStageEvent.Stage} at which {@code WORLD} geometry is processed through the {@code PostChain}.
     *
     * @return the world processing stage
     */
    public RenderLevelStageEvent.Stage processStage() {
        return RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
    }

    /**
     * Returns the {@link RenderLevelStageEvent.Stage} at which the processed {@code WORLD} target is composited to screen.
     *
     * @return the world blit stage
     */
    public RenderLevelStageEvent.Stage blitStage() {
        return RenderLevelStageEvent.Stage.AFTER_LEVEL;
    }

    /**
     * Whether the main scene depth buffer should be copied into this shader's input target at the start of each world frame.
     *
     * @param space the active render space
     * @return {@code true} to copy depth at frame start
     */
    public boolean copyDepthOnStart(RenderSpace space) {
        return false;
    }

    /**
     * Whether an auxiliary depth snapshot {@link RenderTarget} should be allocated and updated before processing.
     *
     * @param space the active render space
     * @return {@code true} if a depth snapshot is required for compositing
     */
    public boolean needsDepthSnapshot(RenderSpace space) {
        return false;
    }

    /**
     * Whether {@link com.goo.goo_lib.client.shader.runtime.ShaderVertexConsumer} should apply CPU-side baked lightmap
     * and directional shading to vertices routed to this post shader.
     *
     * @return {@code false} for emissive effects like bloom, {@code true} otherwise
     */
    public boolean applyBakedLighting() {
        return true;
    }

    /**
     * Returns the {@link MultiBufferSource.BufferSource} used to batch geometry targeting this post shader.
     *
     * @param space the active render space
     * @return the buffer source for this space
     */
    public MultiBufferSource.BufferSource getBufferSource(RenderSpace space) {
        return ShaderManager.SHARED_SHADER_BUFFER;
    }

    /**
     * Returns whether this shader is currently active (primarily used by {@link RenderSpace#SCREEN} shaders).
     *
     * @return {@code true} if active this frame
     */
    public boolean isActive() {
        return true;
    }

    /**
     * Returns whether the client state is ready for this {@link RenderSpace#SCREEN} shader to run.
     *
     * @param mc the Minecraft client instance
     * @return {@code true} if ready to process
     */
    public boolean isReady(Minecraft mc) {
        return mc.level != null && !mc.isPaused();
    }

    /**
     * Invoked at the start of world rendering for {@link RenderSpace#WORLD} instances.
     *
     * @param mainTarget Minecraft's main framebuffer
     * @param instance   the runtime {@link PostInstance}
     */
    public void onFrameStart(RenderTarget mainTarget, PostInstance instance) {
        if (copyDepthOnStart(instance.space)) {
            RenderTarget input = instance.getTarget(this.inputTargetName);
            if (input != null) {
                input.copyDepthFrom(mainTarget);
                instance.depthCopiedThisFrame = true;
            }
            mainTarget.bindWrite(false);
        }
    }

    /**
     * Invoked on every {@link RenderLevelStageEvent} for {@link RenderSpace#WORLD} instances.
     *
     * @param event    the current level render stage event
     * @param instance the runtime {@link PostInstance}
     */
    public void onLevelStage(RenderLevelStageEvent event, PostInstance instance) {
    }

    /**
     * Invoked right before a {@link RenderSpace#SCREEN} shader processes its {@code PostChain}.
     *
     * @param instance the runtime {@link PostInstance}
     * @param event    the {@code AFTER_LEVEL} render event
     */
    public void onBeforeScreenProcess(PostInstance instance, RenderLevelStageEvent event) {
    }

    /**
     * Invoked immediately before {@code instance.postChain.process(...)}.
     *
     * @param instance   the runtime {@link PostInstance}
     * @param mainTarget Minecraft's main framebuffer
     */
    public void onBeforeProcess(PostInstance instance, RenderTarget mainTarget) {
        getBufferSource(instance.space).endBatch();
        if (needsDepthSnapshot(instance.space) && instance.depthSnapshot != null && instance.outputTarget != null) {
            instance.depthSnapshot.copyDepthFrom(instance.outputTarget);
        }
    }

    /**
     * Runs this post shader's processing passes on {@code instance}.
     * Subclasses may override to replace the vanilla 8-bit {@code PostChain} with a custom GPU pipeline.
     *
     * @param instance   the runtime {@link PostInstance}
     * @param deltaTicks frame delta in ticks
     */
    public void process(PostInstance instance, float deltaTicks) {
        if (instance.postChain != null) {
            instance.postChain.process(deltaTicks);
        }
    }

    /**
     * Invoked when {@code instance} is being closed so subclasses can release custom GPU resources.
     *
     * @param instance the runtime {@link PostInstance} being closed
     */
    public void onClose(PostInstance instance) {
    }

    /**
     * Invoked immediately after {@code instance.postChain.process(...)}.
     *
     * @param instance   the runtime {@link PostInstance}
     * @param mainTarget Minecraft's main framebuffer
     */
    public void onAfterProcess(PostInstance instance, RenderTarget mainTarget) {
    }

    /**
     * Composites the processed {@code outputTarget} onto {@code mainTarget}.
     *
     * @param instance   the runtime {@link PostInstance}
     * @param mainTarget Minecraft's main framebuffer
     */
    public void blit(PostInstance instance, RenderTarget mainTarget) {
        blitToScreen(instance.outputTarget, blitMode(instance.space));
    }

    /**
     * Invoked after {@link #blit(PostInstance, RenderTarget)} to clear temporary targets and restore main framebuffer write binding.
     *
     * @param instance the runtime {@link PostInstance}
     */
    public void onAfterBlit(PostInstance instance) {
        if (instance.space != RenderSpace.SCREEN) {
            instance.clearInputAndOutput();
        } else {
            RenderContext.getRestoreTarget(instance.space).bindWrite(false);
        }
    }

    /**
     * Configures uniforms on the geometry {@link ShaderInstance} rendering into this post shader's input target.
     *
     * @param shader the active core geometry shader instance
     * @param effect the {@link ShaderEffect} being rendered
     */
    public void configureGeometryShader(ShaderInstance shader, ShaderEffect effect) {
        shader.safeGetUniform("EncodeHDR").set(0);
    }

    /**
     * Configures uniforms on this post shader's {@link PostPass}es from typed {@link ShaderEffect} parameters.
     *
     * @param passes the passes in the {@code PostChain}
     * @param effect the {@link ShaderEffect} driving this pass
     */
    public void configurePostPasses(List<PostPass> passes, ShaderEffect effect) {
    }

    /**
     * Creates a default {@link ShaderEffect} targeting this post shader.
     *
     * @return a new {@link ShaderEffect} backed by this post shader
     */
    public ShaderEffect effect() {
        return ShaderEffect.post(this);
    }

    /**
     * Standard fullscreen blit helper for {@link BlitMode#ADDITIVE}, {@link BlitMode#TRANSLUCENT}, and {@link BlitMode#OPAQUE}.
     *
     * @param target the source {@link RenderTarget} to blit
     * @param mode   the {@link BlitMode} to apply
     */
    protected static void blitToScreen(RenderTarget target, BlitMode mode) {
        if (target == null) return;
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();

        switch (mode) {
            case ADDITIVE -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
                RenderSystem.disableDepthTest();
                target.blitToScreen(w, h, false);
                RenderSystem.enableDepthTest();
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            }
            case TRANSLUCENT -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(
                        GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                        GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
                RenderSystem.disableDepthTest();
                target.blitToScreen(w, h, false);
                RenderSystem.enableDepthTest();
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            }
            case OPAQUE -> {
                RenderSystem.disableBlend();
                RenderSystem.disableDepthTest();
                target.blitToScreen(w, h, false);
            }
            case CUSTOM -> {
            }
        }
    }
}
