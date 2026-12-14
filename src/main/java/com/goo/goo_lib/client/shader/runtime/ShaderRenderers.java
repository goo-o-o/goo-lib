package com.goo.goo_lib.client.shader.runtime;

import com.goo.goo_lib.client.registry.GLRenderTypes;
import com.goo.goo_lib.client.shader.api.PostInstance;
import com.goo.goo_lib.client.shader.api.PostShader;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.api.ShaderFilter;
import com.goo.goo_lib.client.shader.builtin.Shaders;
import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.mixin.TextureSheetParticleAccessor;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Imperative rendering helpers for wrapping buffers and drawing blocks, entities, items,
 * particles, text, GUI elements, and raw quads with {@link ShaderEffect}s.
 */
@OnlyIn(Dist.CLIENT)
public final class ShaderRenderers {

    private record TextBloomKey(RenderType sourceType, RenderSpace space) {}

    private static final Map<TextBloomKey, RenderType> TEXT_BLOOM_CACHE = new ConcurrentHashMap<>();

    private ShaderRenderers() {}

    /** Clears cached text-bloom {@link RenderType}s (called on resource reload). */
    public static void clearCaches() {
        TEXT_BLOOM_CACHE.clear();
    }

    // ── Buffer Wrapping ────────────────────────────────────────────────────

    /** Wraps {@code bufferSource} with {@code effect} in {@link RenderSpace#WORLD}. */
    public static ShaderVertexConsumer.BufferSource wrap(MultiBufferSource bufferSource, ShaderEffect effect) {
        return new ShaderVertexConsumer.BufferSource(bufferSource, effect, RenderSpace.WORLD);
    }

    /** Wraps {@code bufferSource} with {@code effect} in the specified {@link RenderSpace}. */
    public static ShaderVertexConsumer.BufferSource wrap(MultiBufferSource bufferSource, ShaderEffect effect, RenderSpace space) {
        return new ShaderVertexConsumer.BufferSource(bufferSource, effect, space);
    }

    /** Wraps {@code bufferSource} with multiple {@link ShaderEffect}s in single-pass fan-out. */
    public static ShaderVertexConsumer.BufferSource wrap(MultiBufferSource bufferSource, List<ShaderEffect> effects, RenderSpace space) {
        return new ShaderVertexConsumer.BufferSource(bufferSource, effects, space);
    }

    /** Executes {@code renderAction} with a wrapped {@link MultiBufferSource} and flushes pending quads. */
    public static void render(ShaderEffect effect, MultiBufferSource bufferSource, Consumer<MultiBufferSource> renderAction) {
        renderAction.accept(wrap(bufferSource, effect));
        ShaderManager.flushPendingOnly();
    }

    // ── Blocks, Entities, Items, Particles ─────────────────────────────────

    /** Renders a standalone {@link BlockState} using {@code effect}. */
    public static void renderBlock(
            BlockState state, PoseStack poseStack, MultiBufferSource bufferSource,
            int packedLight, int packedOverlay, ShaderEffect effect
    ) {
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(
                state, poseStack, wrap(bufferSource, effect), packedLight, packedOverlay, ModelData.EMPTY, null
        );
        ShaderManager.flushPendingOnly();
    }

    /** Renders a {@link BlockState} at {@code pos} in {@code level} using {@code effect} with polygon offset. */
    public static void renderBlockInWorld(
            BlockState state, BlockPos pos, BlockAndTintGetter level, PoseStack poseStack,
            MultiBufferSource bufferSource, int packedLight, int packedOverlay, ShaderEffect effect
    ) {
        ShaderEffect worldBlockEffect = effect.withPolygonOffset(true);
        RenderType shaderType = worldBlockEffect.resolveRenderType(null, InventoryMenu.BLOCK_ATLAS, RenderSpace.WORLD);
        WorldBlockShaderCache.collectBlockQuads(
                state, pos, level, poseStack, bufferSource.getBuffer(shaderType), packedLight, packedOverlay, worldBlockEffect
        );
    }

    /** Renders {@code entity} with {@code effect} in the current {@link RenderContext#currentSpace()}. */
    public static void renderEntity(
            Entity entity, double x, double y, double z, float yaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, ShaderEffect effect
    ) {
        Minecraft.getInstance().getEntityRenderDispatcher().render(
                entity, x, y, z, yaw, partialTicks, poseStack, wrap(bufferSource, effect, RenderContext.currentSpace()), packedLight
        );
        ShaderManager.flushPendingOnly();
    }

    /** Renders {@code stack} with {@code effect}, choosing {@code GUI} or {@code WORLD} space from {@code displayContext}. */
    public static void renderItem(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand, PoseStack poseStack,
            MultiBufferSource bufferSource, int packedLight, int packedOverlay, BakedModel model, ShaderEffect effect
    ) {
        RenderSpace space = displayContext == ItemDisplayContext.GUI ? RenderSpace.GUI : RenderContext.currentSpace();
        Minecraft.getInstance().getItemRenderer().render(
                stack, displayContext, leftHand, poseStack, wrap(bufferSource, effect, space), packedLight, packedOverlay, model
        );
        ShaderManager.flushPendingOnly();
    }

    /** Wraps a particle's {@link VertexConsumer} using deferred vertex recording so {@code ParticleEngine} never flushes mid-batch. */
    public static ShaderVertexConsumer wrapParticleBufferDeferred(
            VertexConsumer baseBuffer, @Nullable Particle particle, List<ShaderEffect> effects
    ) {
        TextureAtlasSprite sprite = (particle instanceof TextureSheetParticle sp)
                ? ((TextureSheetParticleAccessor) sp).getSprite()
                : null;
        ResourceLocation particleAtlas = TextureAtlas.LOCATION_PARTICLES;

        List<ShaderVertexConsumer.EffectTarget> targets = new ArrayList<>(effects.size());
        for (ShaderEffect effect : effects) {
            ShaderEffect particleEffect = effect.getCullOverride() == null ? effect.cull(false) : effect;
            RenderType rt = particleEffect.resolveRenderType(null, particleAtlas, RenderSpace.WORLD);
            MultiBufferSource.BufferSource targetSource = particleEffect.getTargetBufferSource(RenderSpace.WORLD);
            Supplier<VertexConsumer> deferredSupplier = () -> ShaderManager.deferBuffer(rt, targetSource);
            targets.add(new ShaderVertexConsumer.EffectTarget(particleEffect, deferredSupplier));
        }

        return new ShaderVertexConsumer(
                () -> baseBuffer,
                targets,
                null,
                particleAtlas,
                sprite
        );
    }

    // ── Raw Quads & GUI Quads ──────────────────────────────────────────────

    /** Draws a textured or untextured world-space quad centered horizontally on X with {@code effect}. */
    public static void drawQuad(
            PoseStack poseStack, ShaderEffect effect, @Nullable ResourceLocation texture,
            float width, float height, float u0, float v0, float u1, float v1, int packedLight, int argbColor
    ) {
        RenderType shaderType = effect.resolveRenderType(null, texture, RenderSpace.WORLD);
        VertexConsumer rawConsumer = effect.getTargetBufferSource(RenderSpace.WORLD).getBuffer(shaderType);
        ShaderVertexConsumer consumer = new ShaderVertexConsumer(
                null, () -> rawConsumer, effect, shaderType, texture, null
        );

        int a = FastColor.ARGB32.alpha(argbColor);
        int r = FastColor.ARGB32.red(argbColor);
        int g = FastColor.ARGB32.green(argbColor);
        int b = FastColor.ARGB32.blue(argbColor);
        float halfW = width * 0.5F;
        Matrix4f matrix = poseStack.last().pose();

        consumer.addVertex(matrix, -halfW, height, 0.0F).setColor(r, g, b, a).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 0.0F, 1.0F);
        consumer.addVertex(matrix, -halfW, 0.0F, 0.0F).setColor(r, g, b, a).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 0.0F, 1.0F);
        consumer.addVertex(matrix, halfW, 0.0F, 0.0F).setColor(r, g, b, a).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 0.0F, 1.0F);
        consumer.addVertex(matrix, halfW, height, 0.0F).setColor(r, g, b, a).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 0.0F, 1.0F);
        consumer.flushPending();
    }

    /** Draws a solid-colored 2D GUI quad with {@code effect}. */
    public static void fillGuiQuad(GuiGraphics guiGraphics, ShaderEffect effect, float x1, float y1, float x2, float y2, float z, int argbColor) {
        blitGuiQuad(guiGraphics, effect, null, x1, y1, x2, y2, z, 0.0F, 0.0F, 1.0F, 1.0F, argbColor);
    }

    /** Draws a textured 2D GUI quad with {@code effect}. */
    public static void blitGuiQuad(
            GuiGraphics guiGraphics, ShaderEffect effect, @Nullable ResourceLocation texture,
            float x1, float y1, float x2, float y2, float z,
            float u0, float v0, float u1, float v1, int argbColor
    ) {
        float minX = Math.min(x1, x2), maxX = Math.max(x1, x2), minY = Math.min(y1, y2), maxY = Math.max(y1, y2);
        int a = FastColor.ARGB32.alpha(argbColor);
        int r = FastColor.ARGB32.red(argbColor);
        int g = FastColor.ARGB32.green(argbColor);
        int b = FastColor.ARGB32.blue(argbColor);

        ShaderEffect guiEffect = effect.withDepthTest(RenderStateShard.LEQUAL_DEPTH_TEST).withCullOverride(false);
        RenderType shaderType = guiEffect.resolveRenderType(null, texture, RenderSpace.GUI);
        Matrix4f matrix = guiGraphics.pose().last().pose();
        VertexConsumer rawConsumer = guiEffect.getTargetBufferSource(RenderSpace.GUI).getBuffer(shaderType);

        if (guiEffect.getFilter() == ShaderFilter.ALL && guiEffect.getInflation() <= 0.0F) {
            rawConsumer.addVertex(matrix, minX, minY, z).setColor(r, g, b, a).setUv(u0, v0);
            rawConsumer.addVertex(matrix, minX, maxY, z).setColor(r, g, b, a).setUv(u0, v1);
            rawConsumer.addVertex(matrix, maxX, maxY, z).setColor(r, g, b, a).setUv(u1, v1);
            rawConsumer.addVertex(matrix, maxX, minY, z).setColor(r, g, b, a).setUv(u1, v0);
            return;
        }

        ShaderVertexConsumer consumer = new ShaderVertexConsumer(
                null, () -> rawConsumer, guiEffect, shaderType, texture, null
        );
        consumer.addVertex(matrix, minX, minY, z).setColor(r, g, b, a).setUv(u0, v0);
        consumer.addVertex(matrix, minX, maxY, z).setColor(r, g, b, a).setUv(u0, v1);
        consumer.addVertex(matrix, maxX, maxY, z).setColor(r, g, b, a).setUv(u1, v1);
        consumer.addVertex(matrix, maxX, minY, z).setColor(r, g, b, a).setUv(u1, v0);
        consumer.flushPending();
    }

    // ── GUI Post-Effect & Scoped Execution ─────────────────────────────────

    /** Renders {@code renderContent} through a chain of one or more GUI {@link ShaderEffect}s. */
    public static void renderGuiWithEffects(GuiGraphics guiGraphics, List<ShaderEffect> effects, Runnable renderContent) {
        if (effects.isEmpty()) {
            renderContent.run();
            return;
        }
        Runnable chain = renderContent;
        for (int i = effects.size() - 1; i >= 0; i--) {
            ShaderEffect effect = effects.get(i);
            Runnable next = chain;
            chain = () -> renderGuiWithEffect(guiGraphics, effect, next);
        }
        chain.run();
    }

    /** Renders {@code renderContent} with a single {@link ShaderEffect} (either via offscreen FBO post-processing or scoped GUI interception). */
    public static void renderGuiWithEffect(GuiGraphics guiGraphics, ShaderEffect effect, Runnable renderContent) {
        guiGraphics.flush();
        PostShader postShader = effect.getPostShader();
        if (postShader != null) {
            PostInstance instance = ShaderManager.getOrCreateInstance(postShader, RenderSpace.GUI);
            RenderTarget target = instance != null ? instance.getTarget(postShader.getInputTargetName()) : null;
            if (instance != null && instance.postChain != null && target != null) {
                postShader.configurePostPasses(instance.postChain.passes, effect);
                if (effect.getPostUniformCallback() != null) {
                    instance.postChain.passes.forEach(effect.getPostUniformCallback());
                }

                if (effect.getMode() == ShaderEffect.RenderMode.OVERLAY) {
                    renderContent.run();
                    guiGraphics.flush();
                }

                target.clear(Minecraft.ON_OSX);
                target.copyDepthFrom(Minecraft.getInstance().getMainRenderTarget());
                target.bindWrite(false);

                ShaderEffect geometryEffect = effect.getFilter() != ShaderFilter.ALL ? effect.withPostShader(null) : null;
                RenderContext.pushGuiEffect(geometryEffect);
                RenderContext.pushGuiRenderTarget(target);
                try {
                    renderContent.run();
                    guiGraphics.flush();
                    ShaderManager.flushAll();
                } finally {
                    RenderContext.popGuiRenderTarget(target);
                    RenderContext.popGuiEffect(geometryEffect);
                }

                instance.enabled = true;
                ShaderManager.processAndBlitImmediate(postShader, RenderSpace.GUI);
                return;
            }
        }

        ShaderEffect scoped = effect.renderSpace(RenderSpace.GUI).cull(false);
        RenderContext.pushGuiEffect(scoped);
        try {
            renderContent.run();
            guiGraphics.flush();
            ShaderManager.flushAll();
        } finally {
            RenderContext.popGuiEffect(scoped);
        }
    }

    // ── Text Bloom RenderType (World + GUI aware) ──────────────────────────

    /** Resolves a cached text-bloom {@link RenderType} appropriate for {@code space} ({@code WORLD} with depth or {@code GUI} without depth). */
    public static RenderType getTextBloomRenderType(RenderType glyphRenderType, RenderSpace space) {
        return TEXT_BLOOM_CACHE.computeIfAbsent(new TextBloomKey(glyphRenderType, space), key -> {
            RenderStateShard.EmptyTextureStateShard texShard = GLRenderTypes.extractTextureShard(key.sourceType());
            ShaderEffect dummyEffect = Shaders.BLOOM.effect();
            RenderType.CompositeState.CompositeStateBuilder builder = RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(Shaders.TEXT_BLOOM::getInstance))
                    .setTransparencyState(RenderStateShard.ADDITIVE_TRANSPARENCY)
                    .setDepthTestState(key.space() == RenderSpace.WORLD
                            ? RenderStateShard.LEQUAL_DEPTH_TEST
                            : RenderStateShard.NO_DEPTH_TEST)
                    .setOutputState(ShaderManager.createOutputShard(Shaders.BLOOM, key.space(), dummyEffect));
            if (texShard != null) {
                builder.setTextureState(texShard);
            }
            return RenderType.create(
                    GooLib.MOD_ID + ":text_bloom_" + key.space().name().toLowerCase(),
                    DefaultVertexFormat.POSITION_TEX_COLOR,
                    VertexFormat.Mode.QUADS,
                    256, false, false,
                    builder.createCompositeState(false)
            );
        });
    }
}
