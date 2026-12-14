package com.goo.goo_lib.client.shader.builtin;

import com.goo.goo_lib.client.shader.api.PostInstance;
import com.goo.goo_lib.client.shader.api.PostShader;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.api.ShaderParam;
import com.goo.goo_lib.common.GooLib;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * Self-contained pixelation post-processing shader owning its depth-aware composite blit pass
 * for {@link RenderSpace#WORLD} and standard translucent blitting for {@link RenderSpace#GUI}.
 */
@OnlyIn(Dist.CLIENT)
public class PixelateShader extends PostShader {

    /** Post-chain JSON location for the pixelation pipeline. */
    public static final ResourceLocation CHAIN_LOCATION = GooLib.loc("shaders/post/pixelate.json");
    /** Typed pixel cell size parameter in screen pixels (default {@code 10.0F}). */
    public static final ShaderParam<Float> PIXEL_SIZE = new ShaderParam<>("pixel_size", Float.class, 10.0F);

    private final float defaultPixelSize;

    /**
     * Constructs a new {@code PixelateShader}.
     *
     * @param id               unique identifier for this pixelate instance
     * @param defaultPixelSize fallback pixel cell size when {@link #PIXEL_SIZE} is not set on the effect
     */
    public PixelateShader(ResourceLocation id, float defaultPixelSize) {
        super(id, CHAIN_LOCATION, "final");
        this.defaultPixelSize = defaultPixelSize;
    }

    /**
     * Creates an independent, keyed {@code PixelateShader} instance with its own default pixel size.
     *
     * @param id               unique identifier for the new instance
     * @param defaultPixelSize default pixel cell size in screen pixels
     * @return a new {@link PixelateShader}
     */
    public static PixelateShader create(ResourceLocation id, float defaultPixelSize) {
        return new PixelateShader(id, defaultPixelSize);
    }

    @Override
    public BlitMode blitMode(RenderSpace space) {
        return space == RenderSpace.WORLD ? BlitMode.CUSTOM : BlitMode.TRANSLUCENT;
    }

    @Override
    public RenderLevelStageEvent.Stage processStage() {
        return RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
    }

    @Override
    public RenderLevelStageEvent.Stage blitStage() {
        return RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
    }

    @Override
    public boolean copyDepthOnStart(RenderSpace space) {
        return space == RenderSpace.WORLD;
    }

    @Override
    public boolean needsDepthSnapshot(RenderSpace space) {
        return space == RenderSpace.WORLD;
    }

    @Override
    public void configurePostPasses(List<PostPass> passes, ShaderEffect effect) {
        float pixelSize = effect.hasParam(PIXEL_SIZE) ? effect.getParam(PIXEL_SIZE) : this.defaultPixelSize;
        for (PostPass pass : passes) {
            pass.getEffect().safeGetUniform("PixelSize").set(pixelSize);
        }
        ShaderInstance composite = Shaders.PIXELATE_COMPOSITE.getInstance();
        if (composite != null) {
            composite.safeGetUniform("PixelSize").set(pixelSize);
        }
    }

    @Override
    public void blit(PostInstance instance, RenderTarget mainTarget) {
        if (instance.space == RenderSpace.WORLD) {
            blitDepthAwareTranslucent(instance.outputTarget, instance.depthSnapshot);
        } else {
            super.blit(instance, mainTarget);
        }
    }

    /**
     * Creates a pixelation {@link ShaderEffect} with the specified pixel cell size.
     *
     * @param pixelSize pixel cell size in screen pixels
     * @return a configured {@link ShaderEffect}
     */
    public ShaderEffect effect(float pixelSize) {
        return effect().param(PIXEL_SIZE, pixelSize);
    }

    private static void blitDepthAwareTranslucent(RenderTarget colorTarget, RenderTarget depthTarget) {
        ShaderInstance shader = Shaders.PIXELATE_COMPOSITE.getInstance();
        if (shader == null || colorTarget == null || depthTarget == null) return;
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);

        GlStateManager._colorMask(true, true, true, false);
        GlStateManager._depthMask(true);
        GlStateManager._viewport(0, 0, w, h);
        shader.setSampler("DiffuseSampler", colorTarget.getColorTextureId());
        shader.setSampler("DepthSampler", depthTarget.getDepthTextureId());

        shader.apply();
        BufferBuilder bb = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLIT_SCREEN);
        bb.addVertex(0.0F, 0.0F, 0.0F);
        bb.addVertex(1.0F, 0.0F, 0.0F);
        bb.addVertex(1.0F, 1.0F, 0.0F);
        bb.addVertex(0.0F, 1.0F, 0.0F);
        BufferUploader.draw(bb.buildOrThrow());
        shader.clear();

        GlStateManager._colorMask(true, true, true, true);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    }
}
