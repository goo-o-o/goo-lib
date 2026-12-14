package com.goo.goo_lib.client.registry;

import com.goo.goo_lib.client.shader.api.CoreShader;
import com.goo.goo_lib.client.shader.builtin.Shaders;
import com.goo.goo_lib.client.shader.runtime.ShaderRenderers;
import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.mixin.CompositeRenderTypeAccessor;
import com.goo.goo_lib.mixin.CompositeStateAccessor;
import com.goo.goo_lib.mixin.EmptyTextureStateShardAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

import java.util.Optional;

import static net.minecraft.client.renderer.RenderStateShard.*;

@OnlyIn(Dist.CLIENT)
public class GLRenderTypes {
    public static final ParticleRenderType PARTICLE_SHEET_TRANSLUCENT_NO_CULL = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textureManager) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.setShader(GameRenderer::getParticleShader);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            RenderSystem.enableBlend();
            RenderSystem.disableCull();
            RenderSystem.defaultBlendFunc();
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public String toString() {
            return "PARTICLE_SHEET_TRANSLUCENT_NO_CULL";
        }
    };

    public static final ParticleRenderType PARTICLE_TRANSLUCENT_NO_CULL = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textureManager) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.enableBlend();
            RenderSystem.disableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        }

        @Override
        public String toString() {
            return "PARTICLE_TRANSLUCENT_NO_CULL";
        }
    };

    public static final ParticleRenderType PARTICLE_SHEET_TRANSLUCENT_NO_FOG = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textureManager) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorTexLightmapShader);
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        }

        @Override
        public String toString() {
            return "PARTICLE_SHEET_TRANSLUCENT_NO_FOG";
        }
    };

    public static void clearCaches() {
        ShaderRenderers.clearCaches();
    }

    // ── RenderType State Introspection Helpers ────────────────────────────

    @Nullable
    public static RenderType.CompositeState extractCompositeState(@Nullable RenderType renderType) {
        if (renderType instanceof RenderType.CompositeRenderType) {
            return ((CompositeRenderTypeAccessor) renderType).getState();
        }
        return null;
    }

    @Nullable
    public static RenderStateShard.EmptyTextureStateShard extractTextureShard(@Nullable RenderType renderType) {
        RenderType.CompositeState state = extractCompositeState(renderType);
        if (state != null) {
            return ((CompositeStateAccessor) (Object) state).getTextureState();
        }
        return null;
    }

    @Nullable
    public static ResourceLocation extractTexture(@Nullable RenderType renderType) {
        RenderStateShard.EmptyTextureStateShard texShard = extractTextureShard(renderType);
        if (texShard != null) {
            Optional<ResourceLocation> opt = ((EmptyTextureStateShardAccessor) texShard).callCutoutTexture();
            return opt.orElse(null);
        }
        return null;
    }

    public static RenderStateShard.CullStateShard extractCull(@Nullable RenderType renderType, RenderStateShard.CullStateShard fallback) {
        RenderType.CompositeState state = extractCompositeState(renderType);
        if (state != null) {
            RenderStateShard.CullStateShard cull = ((CompositeStateAccessor) (Object) state).getCullState();
            if (cull != null) return cull;
        }
        return fallback;
    }

    public static RenderType itemOutline(float[] colors) {
        return Shaders.outline(colors[0], colors[1], colors[2], colors[3])
                .texture(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                .toRenderType();
    }

    public static RenderType entitySeeThrough() {
        return RenderType.create(
                GooLib.MOD_ID + ":entity_see_through",
                DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS,
                1536, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionColorShader))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setWriteMaskState(COLOR_DEPTH_WRITE)
                        .setDepthTestState(NO_DEPTH_TEST)
                        .setCullState(NO_CULL)
                        .createCompositeState(false)
        );
    }

    // ── Custom Dynamic Library Text Shaders ───────────────────────────────

    private static RenderType createTextRenderType(String name, RenderType sourceType, CoreShader coreShader) {
        RenderStateShard.EmptyTextureStateShard texShard = extractTextureShard(sourceType);
        RenderType.CompositeState.CompositeStateBuilder builder = RenderType.CompositeState.builder()
                .setShaderState(new RenderStateShard.ShaderStateShard(coreShader::getInstance))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY);
        if (texShard != null) {
            builder.setTextureState(texShard);
        }
        return RenderType.create(
                GooLib.MOD_ID + ":text_" + name,
                DefaultVertexFormat.POSITION_TEX_COLOR,
                VertexFormat.Mode.QUADS,
                256, false, true,
                builder.createCompositeState(false)
        );
    }

    public static RenderType getSmoothWave(RenderType source) {
        return createTextRenderType("smooth_wave", source, Shaders.TEXT_SMOOTH_WAVE);
    }

    public static RenderType getAcid(RenderType source) {
        return createTextRenderType("acid", source, Shaders.TEXT_ACID);
    }

    public static RenderType getFlame(RenderType source) {
        return createTextRenderType("flame", source, Shaders.TEXT_FLAME);
    }

    public static RenderType getGlitch(RenderType source) {
        return createTextRenderType("glitch", source, Shaders.TEXT_GLITCH);
    }

    public static RenderType getAbyssal(RenderType source) {
        return createTextRenderType("abyssal", source, Shaders.TEXT_ABYSSAL);
    }
}