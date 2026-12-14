package com.goo.goo_lib.client.shader.builtin;

import com.goo.goo_lib.client.shader.api.PostShader;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.api.ShaderParam;
import com.goo.goo_lib.common.GooLib;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Self-contained separable Gaussian blur post-processing shader.
 * Supports both singleton usage and keyed instances ({@link #create(ResourceLocation, float)})
 * when multiple distinct blur radii must coexist in the same frame.
 */
@OnlyIn(Dist.CLIENT)
public class BlurShader extends PostShader {

    /** Post-chain JSON location for the two-pass separable blur pipeline. */
    public static final ResourceLocation CHAIN_LOCATION = GooLib.loc("shaders/post/blur.json");
    /** Typed blur radius parameter in texels (default {@code 15.0F}). */
    public static final ShaderParam<Float> RADIUS = new ShaderParam<>("radius", Float.class, 15.0F);

    private final float defaultRadius;

    /**
     * Constructs a new {@code BlurShader}.
     *
     * @param id            unique identifier for this blur instance
     * @param defaultRadius fallback blur radius in texels when {@link #RADIUS} is not set on the effect
     */
    public BlurShader(ResourceLocation id, float defaultRadius) {
        super(id, CHAIN_LOCATION, "final");
        this.defaultRadius = defaultRadius;
    }

    /**
     * Creates an independent, keyed {@code BlurShader} instance with its own default radius.
     *
     * @param id            unique identifier for the new instance
     * @param defaultRadius default blur radius in texels
     * @return a new {@link BlurShader}
     */
    public static BlurShader create(ResourceLocation id, float defaultRadius) {
        return new BlurShader(id, defaultRadius);
    }

    @Override
    public Set<RenderSpace> supportedSpaces() {
        return EnumSet.of(RenderSpace.WORLD, RenderSpace.GUI, RenderSpace.SCREEN);
    }

    @Override
    public void configurePostPasses(List<PostPass> passes, ShaderEffect effect) {
        float radius = effect.hasParam(RADIUS) ? effect.getParam(RADIUS) : this.defaultRadius;
        for (PostPass pass : passes) {
            pass.getEffect().safeGetUniform("Radius").set(radius);
        }
    }

    /**
     * Creates a blur {@link ShaderEffect} with the specified radius.
     *
     * @param radius blur radius in texels
     * @return a configured {@link ShaderEffect}
     */
    public ShaderEffect effect(float radius) {
        return effect().param(RADIUS, radius);
    }
}
