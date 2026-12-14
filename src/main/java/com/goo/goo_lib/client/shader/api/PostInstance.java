package com.goo.goo_lib.client.shader.api;

import com.goo.goo_lib.client.shader.runtime.RenderContext;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/**
 * Runtime FBO and {@link PostChain} holder for a single {@code (PostShader, RenderSpace)} pair.
 */
@OnlyIn(Dist.CLIENT)
public class PostInstance {

    /** The owning post-processing shader definition. */
    public final PostShader shader;
    /** The render space this instance is bound to. */
    public final RenderSpace space;
    /** The compiled Minecraft {@link PostChain}, or {@code null} if loading failed. */
    @Nullable
    public final PostChain postChain;
    /** The {@code "final"} output render target of the post chain. */
    @Nullable
    public final RenderTarget outputTarget;
    /** Optional offscreen depth snapshot target used for depth-aware compositing. */
    @Nullable
    public final RenderTarget depthSnapshot;

    /** Whether geometry was submitted to this instance during the current frame. */
    public boolean enabled = false;
    /** Whether the scene depth buffer has already been copied into this instance's input target this frame. */
    public boolean depthCopiedThisFrame = false;

    /**
     * Constructs a new {@code PostInstance} and allocates a depth snapshot target if requested.
     *
     * @param shader             the owning {@link PostShader}
     * @param space              the {@link RenderSpace} this instance serves
     * @param postChain          the loaded {@link PostChain}, or {@code null}
     * @param outputTarget       the {@code "final"} render target of the chain, or {@code null}
     * @param needsDepthSnapshot whether to allocate an auxiliary {@link TextureTarget} for depth snapshots
     */
    public PostInstance(
            PostShader shader,
            RenderSpace space,
            @Nullable PostChain postChain,
            @Nullable RenderTarget outputTarget,
            boolean needsDepthSnapshot
    ) {
        this.shader = shader;
        this.space = space;
        this.postChain = postChain;
        this.outputTarget = outputTarget;
        if (outputTarget != null && needsDepthSnapshot) {
            this.depthSnapshot = new TextureTarget(outputTarget.width, outputTarget.height, true, Minecraft.ON_OSX);
        } else {
            this.depthSnapshot = null;
        }
    }

    /**
     * Resolves a named render target from the underlying {@link PostChain}.
     *
     * @param name target name (e.g. {@code "input"} or {@code "final"}), or {@code null} for {@code "final"}
     * @return the resolved {@link RenderTarget}, or {@code null} if unavailable
     */
    @Nullable
    public RenderTarget getTarget(@Nullable String name) {
        if (name == null || "final".equals(name)) {
            return this.outputTarget;
        }
        return this.postChain != null ? this.postChain.getTempTarget(name) : null;
    }

    /**
     * Clears both the {@code "final"} output target and the shader's input target (if distinct),
     * then rebinds Minecraft's main render target for writing.
     */
    public void clearInputAndOutput() {
        if (this.outputTarget != null) {
            this.outputTarget.clear(Minecraft.ON_OSX);
        }
        String inputName = this.shader.getInputTargetName();
        if (!"final".equals(inputName) && this.postChain != null) {
            RenderTarget input = this.postChain.getTempTarget(inputName);
            if (input != null) {
                input.clear(Minecraft.ON_OSX);
            }
        }
        RenderContext.getRestoreTarget(this.space).bindWrite(false);
    }

    /**
     * Resizes the {@link PostChain} and auxiliary depth snapshot to match new framebuffer dimensions.
     *
     * @param width  new framebuffer width in pixels
     * @param height new framebuffer height in pixels
     */
    public void resize(int width, int height) {
        if (this.postChain != null) {
            this.postChain.resize(width, height);
        }
        if (this.depthSnapshot != null) {
            this.depthSnapshot.resize(width, height, Minecraft.ON_OSX);
        }
    }

    /**
     * Releases all GPU resources owned by this instance.
     */
    public void close() {
        this.shader.onClose(this);
        if (this.postChain != null) {
            this.postChain.close();
        }
        if (this.depthSnapshot != null) {
            this.depthSnapshot.destroyBuffers();
        }
    }
}
