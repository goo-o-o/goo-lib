package com.goo.goo_lib.client.shader.runtime;

import com.goo.goo_lib.client.registry.GLRenderTypes;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.api.ShaderFilter;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Universal {@link VertexConsumer} (and inner {@link BufferSource} wrapper) that buffers 4-vertex quads,
 * evaluates {@link ShaderFilter} rules (including {@link ModelPartContext}), and fans out matching quads
 * to one or more {@link ShaderEffect} targets in a single pass.
 */
@OnlyIn(Dist.CLIENT)
public class ShaderVertexConsumer implements VertexConsumer {

    /**
     * Pair of a {@link ShaderEffect} and the lazy {@link VertexConsumer} supplier receiving its matching quads.
     */
    public record EffectTarget(ShaderEffect effect, Supplier<VertexConsumer> consumerSupplier) {}

    /**
     * Wrapping {@link MultiBufferSource} that intercepts draw calls and routes matching geometry through
     * {@link ShaderVertexConsumer} with single-pass multi-effect fan-out.
     */
    public static class BufferSource implements MultiBufferSource {
        @Nullable
        private final MultiBufferSource delegate;
        private final List<ShaderEffect> effects;
        private final RenderSpace defaultSpace;
        private final boolean deferred;
        private final Map<RenderType, ShaderVertexConsumer> consumers = new HashMap<>();
        @Nullable
        private ShaderVertexConsumer lastActiveConsumer;

        /** Creates a {@code BufferSource} for a single {@link ShaderEffect}. */
        public BufferSource(@Nullable MultiBufferSource delegate, ShaderEffect effect, RenderSpace defaultSpace) {
            this(delegate, List.of(effect), defaultSpace, false);
        }

        /** Creates a {@code BufferSource} fanning out across multiple {@link ShaderEffect}s. */
        public BufferSource(@Nullable MultiBufferSource delegate, List<ShaderEffect> effects, RenderSpace defaultSpace) {
            this(delegate, effects, defaultSpace, false);
        }

        /**
         * Creates a {@code BufferSource} with optional deferred vertex recording.
         *
         * @param delegate     underlying buffer source for unreplaced/overlay geometry, or {@code null}
         * @param effects      effects evaluated in single-pass fan-out
         * @param defaultSpace default {@link RenderSpace}
         * @param deferred     {@code true} to defer buffer writes until {@link ShaderManager#flushAll()}
         */
        public BufferSource(@Nullable MultiBufferSource delegate, List<ShaderEffect> effects, RenderSpace defaultSpace, boolean deferred) {
            this.delegate = delegate;
            this.effects = effects;
            this.defaultSpace = defaultSpace;
            this.deferred = deferred;
        }

        @Override
        public @NotNull VertexConsumer getBuffer(@NotNull RenderType renderType) {
            if (this.lastActiveConsumer != null) {
                this.lastActiveConsumer.flushPending();
            }
            ShaderVertexConsumer consumer = this.consumers.computeIfAbsent(renderType, type -> {
                ResourceLocation boundTex = GLRenderTypes.extractTexture(type);
                List<EffectTarget> targets = new ArrayList<>(this.effects.size());
                for (ShaderEffect effect : this.effects) {
                    RenderType shaderType = effect.resolveRenderType(type, boundTex, this.defaultSpace);
                    MultiBufferSource.BufferSource targetSource = effect.getTargetBufferSource(this.defaultSpace);
                    Supplier<VertexConsumer> supplier = this.deferred
                            ? () -> ShaderManager.deferBuffer(shaderType, targetSource)
                            : () -> targetSource.getBuffer(shaderType);
                    targets.add(new EffectTarget(effect, supplier));
                }
                return new ShaderVertexConsumer(
                        this.delegate != null ? () -> this.delegate.getBuffer(type) : null,
                        targets,
                        type,
                        boundTex,
                        null
                );
            });
            this.lastActiveConsumer = consumer;
            return consumer;
        }
    }

    @Nullable
    private final Supplier<VertexConsumer> baseConsumerSupplier;
    private final List<EffectTarget> targets;
    @Nullable
    private final RenderType sourceRenderType;
    @Nullable
    private final ResourceLocation boundTexture;
    @Nullable
    private final TextureAtlasSprite explicitSprite;
    @Nullable
    private BakedQuad currentBakedQuad;

    private int vertexIndex = -1;

    private final float[] vx = new float[4], vy = new float[4], vz = new float[4];
    private final int[] vr = new int[4], vg = new int[4], vb = new int[4], va = new int[4];
    private final float[] vu = new float[4], vv = new float[4];
    private final int[] vu1 = new int[4], vv1 = new int[4], vu2 = new int[4], vv2 = new int[4];
    private final float[] vnx = new float[4], vny = new float[4], vnz = new float[4];
    private final boolean[] hasNormal = new boolean[4];
    private float qnx, qny, qnz;

    /** Constructs a {@link ShaderVertexConsumer} for a single {@link ShaderEffect}. */
    public ShaderVertexConsumer(
            @Nullable VertexConsumer baseConsumer,
            Supplier<VertexConsumer> shaderConsumerSupplier,
            ShaderEffect effect,
            @Nullable RenderType sourceRenderType,
            @Nullable ResourceLocation boundTexture,
            @Nullable TextureAtlasSprite explicitSprite
    ) {
        this(
                baseConsumer != null ? () -> baseConsumer : null,
                List.of(new EffectTarget(effect, shaderConsumerSupplier)),
                sourceRenderType,
                boundTexture,
                explicitSprite
        );
    }

    /** Constructs a {@link ShaderVertexConsumer} fanning out across {@code targets}. */
    public ShaderVertexConsumer(
            @Nullable Supplier<VertexConsumer> baseConsumerSupplier,
            List<EffectTarget> targets,
            @Nullable RenderType sourceRenderType,
            @Nullable ResourceLocation boundTexture,
            @Nullable TextureAtlasSprite explicitSprite
    ) {
        this.baseConsumerSupplier = baseConsumerSupplier;
        this.targets = targets;
        this.sourceRenderType = sourceRenderType;
        this.boundTexture = boundTexture;
        this.explicitSprite = explicitSprite;
        ShaderManager.trackConsumer(this);
    }

    @Override
    public void putBulkData(
            PoseStack.@NotNull Pose pose,
            @NotNull BakedQuad quad,
            float @NotNull [] brightness,
            float red, float green, float blue, float alpha,
            int @NotNull [] lightmap,
            int packedOverlay,
            boolean readExistingColor
    ) {
        BakedQuad prev = this.currentBakedQuad;
        this.currentBakedQuad = quad;
        try {
            VertexConsumer.super.putBulkData(pose, quad, brightness, red, green, blue, alpha, lightmap, packedOverlay, readExistingColor);
            flushPending();
        } finally {
            this.currentBakedQuad = prev;
        }
    }

    @Override
    public @NotNull VertexConsumer addVertex(float x, float y, float z) {
        if (this.vertexIndex == 3) {
            flushQuad();
        }
        int i = ++this.vertexIndex;
        this.vx[i] = x;
        this.vy[i] = y;
        this.vz[i] = z;
        this.vr[i] = this.vg[i] = this.vb[i] = this.va[i] = 255;
        this.vu[i] = this.vv[i] = 0.0F;
        this.vu1[i] = OverlayTexture.NO_OVERLAY & 0xFFFF;
        this.vv1[i] = (OverlayTexture.NO_OVERLAY >> 16) & 0xFFFF;
        this.vu2[i] = LightTexture.FULL_BRIGHT & 0xFFFF;
        this.vv2[i] = (LightTexture.FULL_BRIGHT >> 16) & 0xFFFF;
        this.vnx[i] = 0.0F;
        this.vny[i] = 1.0F;
        this.vnz[i] = 0.0F;
        this.hasNormal[i] = false;
        return this;
    }

    @Override
    public @NotNull VertexConsumer setColor(int red, int green, int blue, int alpha) {
        if (this.vertexIndex >= 0 && this.vertexIndex < 4) {
            this.vr[this.vertexIndex] = red;
            this.vg[this.vertexIndex] = green;
            this.vb[this.vertexIndex] = blue;
            this.va[this.vertexIndex] = alpha;
        }
        return this;
    }

    @Override
    public @NotNull VertexConsumer setUv(float u, float v) {
        if (this.vertexIndex >= 0 && this.vertexIndex < 4) {
            this.vu[this.vertexIndex] = u;
            this.vv[this.vertexIndex] = v;
        }
        return this;
    }

    @Override
    public @NotNull VertexConsumer setUv1(int u, int v) {
        if (this.vertexIndex >= 0 && this.vertexIndex < 4) {
            this.vu1[this.vertexIndex] = u;
            this.vv1[this.vertexIndex] = v;
        }
        return this;
    }

    @Override
    public @NotNull VertexConsumer setUv2(int u, int v) {
        if (this.vertexIndex >= 0 && this.vertexIndex < 4) {
            this.vu2[this.vertexIndex] = u;
            this.vv2[this.vertexIndex] = v;
        }
        return this;
    }

    @Override
    public @NotNull VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
        if (this.vertexIndex >= 0 && this.vertexIndex < 4) {
            this.vnx[this.vertexIndex] = normalX;
            this.vny[this.vertexIndex] = normalY;
            this.vnz[this.vertexIndex] = normalZ;
            this.hasNormal[this.vertexIndex] = true;
        }
        return this;
    }

    /** Flushes any buffered 4-vertex quad that has not yet been emitted. */
    public void flushPending() {
        if (this.vertexIndex == 3) {
            flushQuad();
        }
    }

    private void flushQuad() {
        if (this.vertexIndex < 3) return;
        this.vertexIndex = -1;

        float minU = Math.min(Math.min(vu[0], vu[1]), Math.min(vu[2], vu[3]));
        float maxU = Math.max(Math.max(vu[0], vu[1]), Math.max(vu[2], vu[3]));
        float minV = Math.min(Math.min(vv[0], vv[1]), Math.min(vv[2], vv[3]));
        float maxV = Math.max(Math.max(vv[0], vv[1]), Math.max(vv[2], vv[3]));

        computeOrReadNormal();
        Direction approxDir = Direction.getNearest(this.qnx, this.qny, this.qnz);

        ShaderFilter.QuadContext ctx = new ShaderFilter.QuadContext(
                this.sourceRenderType,
                this.boundTexture,
                this.currentBakedQuad,
                this.explicitSprite,
                minU, maxU, minV, maxV,
                approxDir,
                ModelPartContext.currentPart(),
                ModelPartContext.currentName(),
                ModelPartContext.currentPath()
        );

        boolean anyReplaced = false;
        for (int t = 0; t < this.targets.size(); t++) {
            EffectTarget target = this.targets.get(t);
            ShaderEffect effect = target.effect();
            if (!effect.getFilter().test(ctx)) {
                continue;
            }
            if (effect.getMode() == ShaderEffect.RenderMode.REPLACE) {
                anyReplaced = true;
            }
            VertexConsumer shaderConsumer = target.consumerSupplier().get();
            if (shaderConsumer != null) {
                boolean applyLighting = effect.getPostShader() == null || effect.getPostShader().applyBakedLighting();
                emitVertices(
                        shaderConsumer,
                        effect.getInflation(),
                        this.qnx, this.qny, this.qnz,
                        effect.getRed(),
                        effect.getGreen(),
                        effect.getBlue(),
                        effect.getAlpha(),
                        applyLighting
                );
            }
        }

        if (!anyReplaced && this.baseConsumerSupplier != null) {
            VertexConsumer base = this.baseConsumerSupplier.get();
            if (base != null) {
                emitVertices(base, 0.0F, this.qnx, this.qny, this.qnz, 1.0F, 1.0F, 1.0F, 1.0F, false);
            }
        }
    }

    private void emitVertices(
            VertexConsumer target, float inflation, float fallbackNx, float fallbackNy, float fallbackNz,
            float rMul, float gMul, float bMul, float aMul, boolean applyBakedLighting
    ) {
        float[] shaderColor = RenderSystem.getShaderColor();
        float modR = shaderColor[0];
        float modG = shaderColor[1];
        float modB = shaderColor[2];
        float modA = shaderColor[3];

        for (int i = 0; i < 4; i++) {
            float nx = hasNormal[i] ? vnx[i] : fallbackNx;
            float ny = hasNormal[i] ? vny[i] : fallbackNy;
            float nz = hasNormal[i] ? vnz[i] : fallbackNz;

            float lightR = 1.0F, lightG = 1.0F, lightB = 1.0F;
            if (applyBakedLighting) {
                int packedLight = (vv2[i] << 16) | (vu2[i] & 0xFFFF);
                if (packedLight != LightTexture.FULL_BRIGHT) {
                    Minecraft mc = Minecraft.getInstance();
                    ClientLevel level = mc.level;
                    float blockLight = LightTexture.block(packedLight) / 15.0F;
                    float skyLight = LightTexture.sky(packedLight) / 15.0F;
                    float skyDarken = level != null ? level.getSkyDarken(1.0F) : 1.0F;
                    float effectiveLight = Math.max(blockLight, skyLight * skyDarken);
                    float ambient = 0.08F + 0.92F * (effectiveLight * effectiveLight * 0.4F + effectiveLight * 0.6F);
                    lightR = Math.min(1.0F, ambient + blockLight * 0.06F);
                    lightG = Math.min(1.0F, ambient + blockLight * 0.02F);
                    lightB = ambient;
                }
                if (hasNormal[i]) {
                    float dirShade = Math.min(1.0F, 0.65F + 0.35F * Math.max(0.0F, ny * 0.6F + Math.abs(nx) * 0.2F + Math.abs(nz) * 0.2F));
                    lightR *= dirShade;
                    lightG *= dirShade;
                    lightB *= dirShade;
                }
            }

            float cr = vr[i] * rMul * lightR * modR;
            float cg = vg[i] * gMul * lightG * modG;
            float cb = vb[i] * bMul * lightB * modB;
            float ca = va[i] * aMul * modA;

            // Bake vanilla OverlayTexture hurt flash (v < 8) and Creeper/TNT white swell flash (u > 0)
            if (vv1[i] < 8) {
                cr = cr * 0.55F + 255.0F * 0.45F;
                cg = cg * 0.55F;
                cb = cb * 0.55F;
            }
            if (vu1[i] > 0) {
                float flash = Math.min(1.0F, vu1[i] / 15.0F) * 0.75F;
                cr = cr * (1.0F - flash) + 255.0F * flash;
                cg = cg * (1.0F - flash) + 255.0F * flash;
                cb = cb * (1.0F - flash) + 255.0F * flash;
            }

            target.addVertex(vx[i] + nx * inflation, vy[i] + ny * inflation, vz[i] + nz * inflation)
                    .setColor(
                            Math.clamp(Math.round(cr), 0, 255),
                            Math.clamp(Math.round(cg), 0, 255),
                            Math.clamp(Math.round(cb), 0, 255),
                            Math.clamp(Math.round(ca), 0, 255)
                    )
                    .setUv(vu[i], vv[i])
                    .setUv1(vu1[i], vv1[i])
                    .setUv2(vu2[i], vv2[i])
                    .setNormal(nx, ny, nz);
        }
    }

    private void computeOrReadNormal() {
        if (hasNormal[0]) {
            this.qnx = vnx[0];
            this.qny = vny[0];
            this.qnz = vnz[0];
            return;
        }
        float e1x = vx[1] - vx[0], e1y = vy[1] - vy[0], e1z = vz[1] - vz[0];
        float e2x = vx[2] - vx[1], e2y = vy[2] - vy[1], e2z = vz[2] - vz[1];
        float cx = e1y * e2z - e1z * e2y;
        float cy = e1z * e2x - e1x * e2z;
        float cz = e1x * e2y - e1y * e2x;
        float lenSq = cx * cx + cy * cy + cz * cz;
        if (lenSq > 1.0E-8F) {
            float invLen = (float) (1.0 / Math.sqrt(lenSq));
            this.qnx = cx * invLen;
            this.qny = cy * invLen;
            this.qnz = cz * invLen;
        } else {
            this.qnx = 0.0F;
            this.qny = 1.0F;
            this.qnz = 0.0F;
        }
    }
}
