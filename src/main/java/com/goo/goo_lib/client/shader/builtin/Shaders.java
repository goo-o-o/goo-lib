package com.goo.goo_lib.client.shader.builtin;

import com.goo.goo_lib.client.shader.api.CoreShader;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.goo.goo_lib.common.GooLib;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Central catalog of built-in {@link CoreShader}s, {@link com.goo.goo_lib.client.shader.api.PostShader}s,
 * and fluent {@link ShaderEffect} preset factories.
 */
@OnlyIn(Dist.CLIENT)
public final class Shaders {

    private static final ResourceLocation MAGMA_TEXTURE = ResourceLocation.withDefaultNamespace("textures/block/magma.png");

    // ── Core Shaders ───────────────────────────────────────────────────────

    /** Standard textured/colored passthrough shader supporting universal uniforms and {@code EncodeHDR}. */
    public static final CoreShader PASSTHROUGH = new CoreShader(GooLib.loc("rendertype_passthrough"), DefaultVertexFormat.POSITION_TEX_COLOR);
    /** Fullscreen depth-aware composite shader used by {@link PixelateShader}. */
    public static final CoreShader PIXELATE_COMPOSITE = new CoreShader(GooLib.loc("rendertype_pixelate_composite"), DefaultVertexFormat.BLIT_SCREEN);
    /** Solid-color inflated silhouette shader used for item/entity outlines. */
    public static final CoreShader ITEM_OUTLINE = new CoreShader(GooLib.loc("rendertype_item_outline"), DefaultVertexFormat.POSITION_TEX_COLOR);
    /** Analytical radial-falloff core + halo shader for lightning and static arcs. */
    public static final CoreShader LIGHTNING = new CoreShader(GooLib.loc("rendertype_lightning"), DefaultVertexFormat.POSITION_TEX_COLOR);
    /** Animated procedural fire core shader. */
    public static final CoreShader FIRE = new CoreShader(GooLib.loc("rendertype_fire"), DefaultVertexFormat.POSITION_TEX_COLOR);
    /** Animated procedural molten/lava core shader. */
    public static final CoreShader MOLTEN = new CoreShader(GooLib.loc("rendertype_molten"), DefaultVertexFormat.POSITION_TEX_COLOR);
    /** Animated procedural starfield/galaxy core shader. */
    public static final CoreShader GALAXY = new CoreShader(GooLib.loc("rendertype_galaxy"), DefaultVertexFormat.POSITION_TEX_COLOR);

    /** Text overlay shader for bloomed glyphs with optional smooth-wave vertex displacement. */
    public static final CoreShader TEXT_BLOOM = new CoreShader(GooLib.loc("rendertype_text_bloom"), DefaultVertexFormat.POSITION_TEX_COLOR);
    /** Text shader sampling {@code minecraft:textures/block/magma.png} on sampler 1 for flame-textured glyphs. */
    public static final CoreShader TEXT_FLAME = new CoreShader(
            GooLib.loc("rendertype_text_flame"),
            DefaultVertexFormat.POSITION_TEX_COLOR,
            shader -> RenderSystem.setShaderTexture(1, MAGMA_TEXTURE)
    );
    /** Animated chromatic/scanline glitch text shader. */
    public static final CoreShader TEXT_GLITCH = new CoreShader(
            GooLib.loc("rendertype_text_glitch"),
            DefaultVertexFormat.POSITION_TEX_COLOR,
            shader -> {
                shader.safeGetUniform("UseTexture").set(1);
                shader.safeGetUniform("Intensity").set(1.0F);
                shader.safeGetUniform("Speed").set(1.0F);
            }
    );
    /** Animated abyssal/void aura text overlay shader. */
    public static final CoreShader TEXT_ABYSSAL = new CoreShader(GooLib.loc("rendertype_text_abyssal"), DefaultVertexFormat.POSITION_TEX_COLOR);
    /** Sinusoidal vertex wave displacement text shader. */
    public static final CoreShader TEXT_SMOOTH_WAVE = new CoreShader(GooLib.loc("rendertype_text_smooth_wave"), DefaultVertexFormat.POSITION_TEX_COLOR);
    /** Melting/dripping acid wobble text shader. */
    public static final CoreShader TEXT_ACID = new CoreShader(GooLib.loc("rendertype_text_acid"), DefaultVertexFormat.POSITION_TEX_COLOR);

    // ── Post Shaders ───────────────────────────────────────────────────────

    /** Built-in HDR bloom post-processing shader ({@link RenderSpace#WORLD} and {@link RenderSpace#GUI}). */
    public static final BloomShader BLOOM = new BloomShader(GooLib.loc("bloom"));
    /** Built-in Gaussian blur post-processing shader ({@link RenderSpace#WORLD}, {@link RenderSpace#GUI}, {@link RenderSpace#SCREEN}). */
    public static final BlurShader BLUR = new BlurShader(GooLib.loc("blur"), 15.0F);
    /** Built-in depth-aware pixelation post-processing shader ({@link RenderSpace#WORLD} and {@link RenderSpace#GUI}). */
    public static final PixelateShader PIXELATE = new PixelateShader(GooLib.loc("pixelate"), 10.0F);
    /** Built-in camera-velocity motion blur screen-space shader. */
    public static final MotionBlurShader MOTION_BLUR = new MotionBlurShader(GooLib.loc("motion_blur"));
    /** Built-in stylized impact-frame screen-space shader. */
    public static final ImpactFrameShader IMPACT_FRAME = new ImpactFrameShader(GooLib.loc("impact_frame"));

    private Shaders() {}

    /**
     * Registers all built-in core and post shaders with {@link ShaderManager}.
     * Must be invoked before {@code RegisterShadersEvent} fires.
     */
    public static void registerBuiltins() {
        ShaderManager.registerCore(PASSTHROUGH);
        ShaderManager.registerCore(PIXELATE_COMPOSITE);
        ShaderManager.registerCore(ITEM_OUTLINE);
        ShaderManager.registerCore(LIGHTNING);
        ShaderManager.registerCore(FIRE);
        ShaderManager.registerCore(MOLTEN);
        ShaderManager.registerCore(GALAXY);
        ShaderManager.registerCore(TEXT_BLOOM);
        ShaderManager.registerCore(TEXT_FLAME);
        ShaderManager.registerCore(TEXT_GLITCH);
        ShaderManager.registerCore(TEXT_ABYSSAL);
        ShaderManager.registerCore(TEXT_SMOOTH_WAVE);
        ShaderManager.registerCore(TEXT_ACID);

        ShaderManager.registerPost(BLOOM);
        ShaderManager.registerPost(BLUR);
        ShaderManager.registerPost(PIXELATE);
        ShaderManager.registerPost(MOTION_BLUR);
        ShaderManager.registerPost(IMPACT_FRAME);
    }

    // ── Effect Presets ─────────────────────────────────────────────────────

    /** Returns an additive procedural fire {@link ShaderEffect}. */
    public static ShaderEffect fire() {
        return FIRE.effect().additive();
    }

    /** Returns an additive procedural fire {@link ShaderEffect} with custom intensity and speed. */
    public static ShaderEffect fire(float intensity, float speed) {
        return fire().intensity(intensity).speed(speed);
    }

    /** Returns an additive procedural molten {@link ShaderEffect}. */
    public static ShaderEffect molten() {
        return MOLTEN.effect().additive();
    }

    /** Returns an additive procedural molten {@link ShaderEffect} with custom intensity and speed. */
    public static ShaderEffect molten(float intensity, float speed) {
        return molten().intensity(intensity).speed(speed);
    }

    /** Returns a screen-space procedural galaxy {@link ShaderEffect}. */
    public static ShaderEffect galaxy() {
        return GALAXY.effect().screenSpace();
    }

    /** Returns a screen-space procedural galaxy {@link ShaderEffect} with custom intensity and speed. */
    public static ShaderEffect galaxy(float intensity, float speed) {
        return galaxy().intensity(intensity).speed(speed).withScale(0.0005F);
    }

    /** Returns a default overlay bloom {@link ShaderEffect}. */
    public static ShaderEffect bloom() {
        return BLOOM.effect();
    }

    /** Returns an overlay bloom {@link ShaderEffect} with custom HDR intensity. */
    public static ShaderEffect bloom(float intensity) {
        return BLOOM.effect(intensity);
    }

    /** Returns an overlay bloom {@link ShaderEffect} with custom intensity and spread multiplier. */
    public static ShaderEffect bloom(float intensity, float spreadMultiplier) {
        return BLOOM.effect(intensity, spreadMultiplier);
    }

    /** Returns a default blur {@link ShaderEffect}. */
    public static ShaderEffect blur() {
        return BLUR.effect();
    }

    /** Returns a blur {@link ShaderEffect} with custom blur radius in texels. */
    public static ShaderEffect blur(float radius) {
        return BLUR.effect(radius);
    }

    /** Returns a default pixelate {@link ShaderEffect}. */
    public static ShaderEffect pixelate() {
        return PIXELATE.effect();
    }

    /** Returns a pixelate {@link ShaderEffect} with custom pixel cell size. */
    public static ShaderEffect pixelate(float pixelSize) {
        return PIXELATE.effect(pixelSize);
    }

    /** Returns an inflated overlay outline {@link ShaderEffect} with the specified RGBA color. */
    public static ShaderEffect outline(float r, float g, float b, float a) {
        return ITEM_OUTLINE.effect()
                .overlay()
                .inflate(0.008F)
                .uniform("OutlineColor", r, g, b, a);
    }

    /** Returns an acid wobble {@link ShaderEffect}. */
    public static ShaderEffect acid() {
        return TEXT_ACID.effect();
    }

    /** Returns a flame-textured {@link ShaderEffect}. */
    public static ShaderEffect flame() {
        return TEXT_FLAME.effect();
    }

    /** Returns a glitch {@link ShaderEffect}. */
    public static ShaderEffect glitch() {
        return TEXT_GLITCH.effect();
    }

    /** Returns a glitch {@link ShaderEffect} with custom intensity and speed. */
    public static ShaderEffect glitch(float intensity, float speed) {
        return glitch().intensity(intensity).speed(speed);
    }

    /** Returns an abyssal {@link ShaderEffect}. */
    public static ShaderEffect abyssal() {
        return TEXT_ABYSSAL.effect();
    }

    /** Returns a smooth-wave {@link ShaderEffect}. */
    public static ShaderEffect smoothWave() {
        return TEXT_SMOOTH_WAVE.effect();
    }
}
