package com.goo.goo_lib.client.particle.gui;

import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.builtin.BloomShader;
import com.goo.goo_lib.client.shader.builtin.Shaders;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 2D GUI-space procedural lightning arc particle rendered via {@link Shaders#LIGHTNING}
 * with optional {@link Shaders#BLOOM} HDR glow in {@link RenderSpace#GUI}.
 */
@OnlyIn(Dist.CLIENT)
public class LightningGuiParticle extends GuiParticle {

    private record GuiChain(float[] xs, float[] ys, float thicknessScale, float alphaScale) {}

    private record GuiLightningKey(
            int coreColor, float coreRatio, float edgeSharpness, boolean additive,
            boolean bloom, float bloomIntensity, float bloomSpread
    ) {}

    private final float x1, y1, x2, y2;
    private final int coreColor;
    private final int outerColor;
    private final float thickness;
    private final float coreRatio;
    private final float edgeSharpness;
    private final float bloomIntensity;
    private final float bloomSpread;
    private final List<GuiChain> chains;

    public LightningGuiParticle(
            float x1, float y1, float x2, float y2, int z,
            int lifetime, float thickness,
            int coreColor, int outerColor,
            float coreRatio, float edgeSharpness, boolean additive,
            float bloomIntensity, float bloomSpread
    ) {
        super(
                outerColor, x1, y1, z, 0.0F, 0.0F, lifetime, thickness,
                FastColor.ARGB32.red(outerColor) / 255.0F,
                FastColor.ARGB32.green(outerColor) / 255.0F,
                FastColor.ARGB32.blue(outerColor) / 255.0F,
                1.0F
        );
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.thickness = Math.max(0.25F, thickness);
        this.coreColor = coreColor;
        this.outerColor = outerColor;
        this.coreRatio = Mth.clamp(coreRatio, 0.0F, 1.0F);
        this.edgeSharpness = Math.max(0.5F, edgeSharpness);
        this.additive = additive;
        this.bloomIntensity = bloomIntensity;
        this.bloomSpread = bloomSpread;
        this.chains = generate2DBolt(x1, y1, x2, y2, ThreadLocalRandom.current().nextLong());
    }

    private static List<GuiChain> generate2DBolt(float sx, float sy, float ex, float ey, long seed) {
        List<GuiChain> result = new ArrayList<>();
        Random rand = new Random(seed);
        build2DChain(result, sx, sy, ex, ey, rand, 3, 0, 1.0F, 1.0F);
        return result;
    }

    private static void build2DChain(
            List<GuiChain> out,
            float sx, float sy, float ex, float ey,
            Random rand, int subdivisions, int depth, float thickScale, float alphaScale
    ) {
        int count = 2;
        float[] xs = new float[(1 << subdivisions) + 1];
        float[] ys = new float[(1 << subdivisions) + 1];
        xs[0] = sx; ys[0] = sy;
        xs[1] = ex; ys[1] = ey;

        float dx = ex - sx;
        float dy = ey - sy;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 0.5F) return;
        float px = -dy / len;
        float py = dx / len;
        float disp = len * 0.35F;

        float[] nextX = new float[xs.length];
        float[] nextY = new float[ys.length];

        for (int step = 0; step < subdivisions; step++) {
            int nextCount = 0;
            for (int i = 0; i < count - 1; i++) {
                float mx = (xs[i] + xs[i + 1]) * 0.5F;
                float my = (ys[i] + ys[i + 1]) * 0.5F;
                float offset = (rand.nextFloat() * 2.0F - 1.0F) * disp;
                mx += px * offset;
                my += py * offset;

                nextX[nextCount] = xs[i];
                nextY[nextCount] = ys[i];
                nextCount++;
                nextX[nextCount] = mx;
                nextY[nextCount] = my;
                nextCount++;

                if (depth < 1 && step == 1 && rand.nextFloat() < 0.45F) {
                    float angle = (rand.nextFloat() - 0.5F) * 1.4F;
                    float cos = Mth.cos(angle);
                    float sin = Mth.sin(angle);
                    float bLen = len * 0.42F;
                    float bx = (dx / len * cos - dy / len * sin) * bLen;
                    float by = (dx / len * sin + dy / len * cos) * bLen;
                    build2DChain(out, mx, my, mx + bx, my + by, rand, Math.max(1, subdivisions - 1), depth + 1, thickScale * 0.55F, alphaScale * 0.75F);
                }
            }
            nextX[nextCount] = xs[count - 1];
            nextY[nextCount] = ys[count - 1];
            nextCount++;

            System.arraycopy(nextX, 0, xs, 0, nextCount);
            System.arraycopy(nextY, 0, ys, 0, nextCount);
            count = nextCount;
            disp *= 0.52F;
        }

        float[] finalX = new float[count];
        float[] finalY = new float[count];
        System.arraycopy(xs, 0, finalX, 0, count);
        System.arraycopy(ys, 0, finalY, 0, count);
        out.addFirst(new GuiChain(finalX, finalY, thickScale, alphaScale));
    }

    @Override
    public void render(GuiGraphics graphics, float partialTick) {
        if (this.chains.isEmpty()) return;

        float progress = Mth.clamp((this.age + partialTick) / Math.max(1.0F, this.lifetime), 0.0F, 1.0F);
        if (progress >= 1.0F) return;

        float fade = 1.0F - progress * progress;
        float thickMul = 1.0F - progress * 0.65F;

        int outerR = FastColor.ARGB32.red(this.outerColor);
        int outerG = FastColor.ARGB32.green(this.outerColor);
        int outerB = FastColor.ARGB32.blue(this.outerColor);

        float cr = FastColor.ARGB32.red(this.coreColor) / 255.0F;
        float cg = FastColor.ARGB32.green(this.coreColor) / 255.0F;
        float cb = FastColor.ARGB32.blue(this.coreColor) / 255.0F;

        Matrix4f matrix = graphics.pose().last().pose();
        float zPos = (float) this.z;

        ShaderEffect base = Shaders.LIGHTNING.effect()
                .renderSpace(RenderSpace.GUI)
                .depthTest(RenderStateShard.NO_DEPTH_TEST)
                .cull(false);
        base = this.additive ? base.additive() : base.translucent();

        ShaderEffect coreEffect = base
                .uniform("CoreColor", cr, cg, cb, 1.0F)
                .uniform("EdgeSharpness", this.edgeSharpness)
                .uniform("CoreRatio", this.coreRatio)
                .cacheKey(new GuiLightningKey(this.coreColor, this.coreRatio, this.edgeSharpness, this.additive, false, 0.0F, 0.0F));

        RenderType coreType = coreEffect.resolveRenderType(null, null, RenderSpace.GUI);
        VertexConsumer coreConsumer = coreEffect.getTargetBufferSource(RenderSpace.GUI).getBuffer(coreType);
        emitChains(coreConsumer, matrix, zPos, fade, thickMul, outerR, outerG, outerB);

        if (this.bloomIntensity > 0.0F) {
            ShaderEffect bloomEffect = Shaders.LIGHTNING.effect()
                    .renderSpace(RenderSpace.GUI)
                    .depthTest(RenderStateShard.NO_DEPTH_TEST)
                    .cull(false)
                    .additive()
                    .chain(Shaders.BLOOM)
                    .intensity(this.bloomIntensity)
                    .param(BloomShader.SPREAD, this.bloomSpread)
                    .uniform("CoreColor", cr, cg, cb, 1.0F)
                    .uniform("EdgeSharpness", this.edgeSharpness)
                    .uniform("CoreRatio", this.coreRatio)
                    .cacheKey(new GuiLightningKey(this.coreColor, this.coreRatio, this.edgeSharpness, this.additive, true, this.bloomIntensity, this.bloomSpread));
            RenderType bloomType = bloomEffect.resolveRenderType(null, null, RenderSpace.GUI);
            VertexConsumer bloomConsumer = bloomEffect.getTargetBufferSource(RenderSpace.GUI).getBuffer(bloomType);
            emitChains(bloomConsumer, matrix, zPos, fade, thickMul, outerR, outerG, outerB);
        }
    }

    private void emitChains(
            VertexConsumer consumer, Matrix4f matrix, float zPos,
            float fade, float thickMul, int outerR, int outerG, int outerB
    ) {
        for (GuiChain chain : this.chains) {
            int n = chain.xs().length;
            if (n < 2) continue;

            int alpha = Mth.clamp(Math.round(fade * chain.alphaScale() * 255.0F), 0, 255);
            if (alpha <= 2) continue;

            float halfW = this.thickness * thickMul * chain.thicknessScale();
            float invSegs = 1.0F / (n - 1);

            for (int i = 0; i < n - 1; i++) {
                float u0 = i * invSegs;
                float u1 = (i + 1) * invSegs;
                float dx = chain.xs()[i + 1] - chain.xs()[i];
                float dy = chain.ys()[i + 1] - chain.ys()[i];
                float segLen = Mth.sqrt(dx * dx + dy * dy);
                if (segLen < 1.0E-4F) continue;

                float nx = -dy / segLen;
                float ny = dx / segLen;
                float ox = nx * halfW;
                float oy = ny * halfW;

                float px0 = chain.xs()[i], py0 = chain.ys()[i];
                float px1 = chain.xs()[i + 1], py1 = chain.ys()[i + 1];

                emitQuad(consumer, matrix, px0, py0, px1, py1, ox, oy, zPos, u0, u1, outerR, outerG, outerB, alpha);
            }
        }
    }

    private static void emitQuad(
            VertexConsumer consumer, Matrix4f matrix,
            float x0, float y0, float x1, float y1,
            float ox, float oy, float z,
            float u0, float u1,
            int r, int g, int b, int a
    ) {
        consumer.addVertex(matrix, x0 - ox, y0 - oy, z).setColor(r, g, b, a).setUv(u0, 0.0F);
        consumer.addVertex(matrix, x0 + ox, y0 + oy, z).setColor(r, g, b, a).setUv(u0, 1.0F);
        consumer.addVertex(matrix, x1 + ox, y1 + oy, z).setColor(r, g, b, a).setUv(u1, 1.0F);
        consumer.addVertex(matrix, x1 - ox, y1 - oy, z).setColor(r, g, b, a).setUv(u1, 0.0F);
    }
}
