package com.goo.goo_lib.client.shader.builtin;

import com.goo.goo_lib.client.shader.api.PostInstance;
import com.goo.goo_lib.client.shader.api.PostShader;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.api.ShaderParam;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.common.GooLib;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.EnumMap;
import java.util.List;

/**
 * Self-contained HDR bloom post-processing shader supporting both {@link RenderSpace#WORLD}
 * (blocks, entities, items, particles, world-space text) and {@link RenderSpace#GUI}
 * (HUD/screen text, items, widgets).
 */
@OnlyIn(Dist.CLIENT)
public class BloomShader extends PostShader {

    /** Post-chain JSON location for the multi-pass downsample/upsample bloom pipeline. */
    public static final ResourceLocation CHAIN_LOCATION = GooLib.loc("shaders/post/bloom.json");
    /** Typed spread multiplier parameter (default {@code 1.0F}). */
    public static final ShaderParam<Float> SPREAD = new ShaderParam<>("spread", Float.class, 1.0F);

    private final EnumMap<RenderSpace, HdrBloomPyramid> pyramids = new EnumMap<>(RenderSpace.class);
    private float activeSpread = 1.0F;

    private final MultiBufferSource.BufferSource worldBufferSource =
            MultiBufferSource.immediate(new ByteBufferBuilder(1024 * 512));

    /**
     * Constructs a new {@code BloomShader} with the given unique ID.
     *
     * @param id unique identifier for this bloom instance
     */
    public BloomShader(ResourceLocation id) {
        super(id, CHAIN_LOCATION, "input");
    }

    /**
     * Creates an independent, keyed {@code BloomShader} instance for isolated bloom passes.
     *
     * @param id unique identifier for the new instance
     * @return a new {@link BloomShader}
     */
    public static BloomShader create(ResourceLocation id) {
        return new BloomShader(id);
    }

    @Override
    public BlitMode blitMode(RenderSpace space) {
        return BlitMode.ADDITIVE;
    }

    @Override
    public RenderLevelStageEvent.Stage processStage() {
        return RenderLevelStageEvent.Stage.AFTER_PARTICLES;
    }

    @Override
    public RenderLevelStageEvent.Stage blitStage() {
        return RenderLevelStageEvent.Stage.AFTER_PARTICLES;
    }

    @Override
    public boolean applyBakedLighting() {
        return false;
    }

    @Override
    public MultiBufferSource.BufferSource getBufferSource(RenderSpace space) {
        return space == RenderSpace.WORLD ? this.worldBufferSource : ShaderManager.SHARED_SHADER_BUFFER;
    }

    @Override
    public void configureGeometryShader(ShaderInstance shader, ShaderEffect effect) {
        shader.safeGetUniform("EncodeHDR").set(1);
    }

    @Override
    public void configurePostPasses(List<PostPass> passes, ShaderEffect effect) {
        this.activeSpread = Mth.clamp(effect.hasParam(SPREAD) ? effect.getParam(SPREAD) : 1.0F, 0.75F, 1.5F);
    }

    @Override
    public void process(PostInstance instance, float deltaTicks) {
        RenderTarget input = instance.getTarget(getInputTargetName());
        if (input != null) {
            this.pyramids.computeIfAbsent(instance.space, k -> new HdrBloomPyramid())
                    .process(input, this.activeSpread);
        }
    }

    @Override
    public void blit(PostInstance instance, RenderTarget mainTarget) {
        HdrBloomPyramid pyramid = this.pyramids.get(instance.space);
        if (pyramid != null) {
            pyramid.composite(mainTarget, 1.0F);
        }
    }

    @Override
    public void onClose(PostInstance instance) {
        HdrBloomPyramid pyramid = this.pyramids.remove(instance.space);
        if (pyramid != null) {
            pyramid.close();
        }
    }

    @Override
    public void onLevelStage(RenderLevelStageEvent event, PostInstance instance) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            if (instance.enabled && instance.postChain != null) {
                RenderTarget bloomInput = instance.getTarget(getInputTargetName());
                if (bloomInput != null) {
                    RenderTarget mainTarget = Minecraft.getInstance().getMainRenderTarget();
                    bloomInput.copyDepthFrom(mainTarget);
                    instance.depthCopiedThisFrame = true;
                    mainTarget.bindWrite(false);
                }
            } else {
                instance.depthCopiedThisFrame = false;
            }
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            if (ShaderManager.hasPendingDeferredEffects()) {
                instance.depthCopiedThisFrame = false;
            }
        }
    }

    @Override
    public ShaderEffect effect() {
        return super.effect().overlay().intensity(0.25F);
    }

    /**
     * Creates an overlay bloom {@link ShaderEffect} with the specified HDR intensity.
     *
     * @param intensity normalized bloom intensity ({@code 0.0F..1.0F+})
     * @return a configured {@link ShaderEffect}
     */
    public ShaderEffect effect(float intensity) {
        return effect().intensity(intensity);
    }

    /**
     * Creates an overlay bloom {@link ShaderEffect} with custom intensity and spread multiplier.
     *
     * @param intensity        normalized bloom intensity
     * @param spreadMultiplier blur spread multiplier
     * @return a configured {@link ShaderEffect}
     */
    public ShaderEffect effect(float intensity, float spreadMultiplier) {
        return effect().intensity(intensity).param(SPREAD, spreadMultiplier);
    }
}
