package com.goo.goo_lib.client.render.lightning;

import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.builtin.BloomShader;
import com.goo.goo_lib.client.shader.builtin.Shaders;
import com.goo.goo_lib.util.lightning.LightningConfig;
import com.goo.goo_lib.util.lightning.LightningInstance;
import com.goo.goo_lib.util.lightning.LightningUtil;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Renders all active {@link LightningInstance}s as smooth camera-facing analytical ribbons
 * with optional {@link Shaders#BLOOM} HDR glow passes.
 */
@OnlyIn(Dist.CLIENT)
public final class LightningRenderer {

    private record LightningCacheKey(
            int coreColor, float edgeSharpness, float coreRatio, boolean additive,
            boolean bloom, float bloomIntensity, float bloomSpread
    ) {}

    private LightningRenderer() {}

    /**
     * Renders all active lightning bolts, multi-hop chains, one-shot bursts, and static areas during {@code AFTER_TRANSLUCENT_BLOCKS}.
     */
    public static void render(RenderLevelStageEvent event) {
        List<LightningInstance> active = LightningUtil.getActiveInstances();
        if (active.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;

        Vec3 camPos = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);

        for (LightningInstance instance : active) {
            renderInstance(instance, level, camPos, partialTick);
        }
    }

    private static void renderInstance(
            LightningInstance instance, ClientLevel level, Vec3 camPos, float partialTick
    ) {
        LightningConfig config = instance.getConfig();
        ShaderEffect coreEffect = buildCoreEffect(config, instance);
        RenderType coreType = coreEffect.resolveRenderType(null, null, RenderSpace.WORLD);
        VertexConsumer coreConsumer = coreEffect.getTargetBufferSource(RenderSpace.WORLD).getBuffer(coreType);
        renderInstancePass(instance, level, camPos, partialTick, coreConsumer);

        ShaderEffect bloomEffect = buildBloomEffect(config);
        if (bloomEffect != null) {
            RenderType bloomType = bloomEffect.resolveRenderType(null, null, RenderSpace.WORLD);
            VertexConsumer bloomConsumer = bloomEffect.getTargetBufferSource(RenderSpace.WORLD).getBuffer(bloomType);
            renderInstancePass(instance, level, camPos, partialTick, bloomConsumer);
        }
    }

    private static void renderInstancePass(
            LightningInstance instance, ClientLevel level, Vec3 camPos, float partialTick, VertexConsumer consumer
    ) {
        LightningConfig config = instance.getConfig();
        switch (instance.getMode()) {
            case POINT_TO_POINT -> {
                Vec3 start = instance.getDynamicStart() != null ? instance.getDynamicStart().get() : instance.getPoints().get(0);
                Vec3 end = instance.getDynamicEnd() != null ? instance.getDynamicEnd().get() : instance.getPoints().get(1);
                renderSingleBolt(
                        start, end, config, instance.getSeed(),
                        instance.getAgeTicks() + partialTick, config.getDurationTicks(),
                        1.0F, camPos, consumer
                );
            }
            case CHAIN_POINTS -> {
                List<Vec3> pts = instance.getPoints();
                for (int i = 0; i < pts.size() - 1; i++) {
                    float hopAge = (instance.getAgeTicks() + partialTick) - i * Math.max(0, config.getHopDelayTicks());
                    if (hopAge < 0.0F || hopAge >= config.getDurationTicks()) continue;
                    renderSingleBolt(
                            pts.get(i), pts.get(i + 1), config, instance.getSeed() + i * 31L,
                            hopAge, config.getDurationTicks(),
                            1.0F, camPos, consumer
                    );
                }
            }
            case CHAIN_ENTITIES -> {
                int[] ids = instance.getEntityIds();
                List<Vec3> resolved = new ArrayList<>(ids.length);
                for (int id : ids) {
                    Entity e = level.getEntity(id);
                    if (e != null) {
                        resolved.add(e.getPosition(partialTick).add(0.0, e.getBbHeight() * 0.5, 0.0));
                    }
                }
                for (int i = 0; i < resolved.size() - 1; i++) {
                    float hopAge = (instance.getAgeTicks() + partialTick) - i * Math.max(0, config.getHopDelayTicks());
                    if (hopAge < 0.0F || hopAge >= config.getDurationTicks()) continue;
                    renderSingleBolt(
                            resolved.get(i), resolved.get(i + 1), config, instance.getSeed() + i * 31L,
                            hopAge, config.getDurationTicks(),
                            1.0F, camPos, consumer
                    );
                }
            }
            case BURST_ENTITY -> renderBurstEntity(instance, level, camPos, partialTick, consumer);
            case BURST_POINT -> renderBurstPoint(instance, level, camPos, partialTick, consumer);
            case AREA -> renderArea(instance, level, camPos, partialTick, consumer);
        }
    }

    private static void renderBurstEntity(
            LightningInstance instance, ClientLevel level, Vec3 camPos, float partialTick,
            VertexConsumer consumer
    ) {
        Entity entity = level.getEntity(instance.getBurstEntityId());
        if (entity == null) return;

        LightningConfig config = instance.getConfig();
        Vec3 entityPos = entity.getPosition(partialTick);

        if (!instance.isBurstInitialized()) {
            instance.setBurstInitialized(true);
            AABB localBox = entity.getBoundingBox().move(-entity.getX(), -entity.getY(), -entity.getZ());
            Random rand = ThreadLocalRandom.current();
            int count = Math.max(1, config.getBurstCount());

            for (int i = 0; i < count; i++) {
                int subLife = jitterLifetime(config, rand);
                float subThick = jitterThickness(config, rand);

                // Mix surface-crawl arcs and outward mob/block-snapping arcs
                if (rand.nextBoolean()) {
                    Vec3[] rel = LightningBoltGenerator.generateSurfaceArc(localBox, rand, config.getArcLength());
                    instance.getSubArcs().add(new LightningInstance.SubArc(
                            rel[0], rel[1], true, entity.getId(), rand.nextLong(), subLife, subThick
                    ));
                } else {
                    Vec3 localStart = new Vec3(0.0, entity.getBbHeight() * (0.25 + rand.nextDouble() * 0.65), 0.0);
                    Vec3 worldStart = entityPos.add(localStart);
                    LightningBoltGenerator.SnapTarget snapped = LightningBoltGenerator.findNearbySnapTarget(
                            level, worldStart, config.getBurstRadius(), entity, rand
                    );
                    if (snapped != null) {
                        instance.getSubArcs().add(new LightningInstance.SubArc(
                                localStart, snapped.point(), true, snapped.targetEntityId(),
                                rand.nextLong(), subLife, subThick
                        ));
                    } else {
                        Vec3 fallbackEnd = worldStart.add(
                                (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength(),
                                (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength(),
                                (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength()
                        );
                        instance.getSubArcs().add(new LightningInstance.SubArc(
                                localStart, fallbackEnd, true, -1,
                                rand.nextLong(), subLife, subThick
                        ));
                    }
                }
            }
        }

        renderSubArcs(instance, level, entityPos, config, camPos, partialTick, consumer);
    }

    private static void renderBurstPoint(
            LightningInstance instance, ClientLevel level, Vec3 camPos, float partialTick,
            VertexConsumer consumer
    ) {
        Vec3 center = instance.getAreaCenter();
        if (center == null) return;
        LightningConfig config = instance.getConfig();

        if (!instance.isBurstInitialized()) {
            instance.setBurstInitialized(true);
            Random rand = ThreadLocalRandom.current();
            int count = Math.max(1, config.getBurstCount());

            for (int i = 0; i < count; i++) {
                int subLife = jitterLifetime(config, rand);
                float subThick = jitterThickness(config, rand);
                LightningBoltGenerator.SnapTarget snapped = LightningBoltGenerator.findNearbySnapTarget(
                        level, center, config.getBurstRadius(), null, rand
                );
                if (snapped != null) {
                    instance.getSubArcs().add(new LightningInstance.SubArc(
                            center, snapped.point(), false, snapped.targetEntityId(),
                            rand.nextLong(), subLife, subThick
                    ));
                } else {
                    Vec3 fallbackEnd = center.add(
                            (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength(),
                            (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength(),
                            (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength()
                    );
                    instance.getSubArcs().add(new LightningInstance.SubArc(
                            center, fallbackEnd, false, -1,
                            rand.nextLong(), subLife, subThick
                    ));
                }
            }
        }

        renderSubArcs(instance, level, Vec3.ZERO, config, camPos, partialTick, consumer);
    }

    private static void renderArea(
            LightningInstance instance, ClientLevel level, Vec3 camPos, float partialTick,
            VertexConsumer consumer
    ) {
        Vec3 center = instance.getAreaCenter();
        if (center == null) return;
        LightningConfig config = instance.getConfig();

        if (!instance.isBurstInitialized()) {
            instance.setBurstInitialized(true);
            float radius = Math.max(0.5F, instance.getAreaRadius());
            Random rand = ThreadLocalRandom.current();
            int count = Math.max(1, config.getBurstCount());

            for (int i = 0; i < count; i++) {
                Vec3 start = center.add(
                        (rand.nextDouble() - 0.5) * 2.0 * radius,
                        (rand.nextDouble() - 0.5) * 2.0 * radius,
                        (rand.nextDouble() - 0.5) * 2.0 * radius
                );
                LightningBoltGenerator.SnapTarget snapped = LightningBoltGenerator.findNearbySnapTarget(
                        level, start, config.getBurstRadius(), null, rand
                );
                int subLife = jitterLifetime(config, rand);
                float subThick = jitterThickness(config, rand);

                if (snapped != null) {
                    instance.getSubArcs().add(new LightningInstance.SubArc(
                            start, snapped.point(), false, snapped.targetEntityId(),
                            rand.nextLong(), subLife, subThick
                    ));
                } else {
                    Vec3 fallbackEnd = start.add(
                            (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength(),
                            (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength(),
                            (rand.nextDouble() - 0.5) * 2.0 * config.getArcLength()
                    );
                    instance.getSubArcs().add(new LightningInstance.SubArc(
                            start, fallbackEnd, false, -1,
                            rand.nextLong(), subLife, subThick
                    ));
                }
            }
        }

        renderSubArcs(instance, level, Vec3.ZERO, config, camPos, partialTick, consumer);
    }

    private static void renderSubArcs(
            LightningInstance instance, ClientLevel level, Vec3 sourceEntityPos, LightningConfig config,
            Vec3 camPos, float partialTick, VertexConsumer consumer
    ) {
        for (LightningInstance.SubArc arc : instance.getSubArcs()) {
            Vec3 s = arc.startEntityRelative ? sourceEntityPos.add(arc.start) : arc.start;
            Vec3 e;
            if (arc.targetEntityId >= 0) {
                Entity target = level.getEntity(arc.targetEntityId);
                if (target == null) continue;
                e = target.getPosition(partialTick).add(arc.end);
            } else {
                e = arc.end;
            }
            renderSingleBolt(
                    s, e, config, arc.seed,
                    arc.ageTicks + partialTick, arc.maxLifeTicks,
                    arc.thicknessScale, camPos, consumer
            );
        }
    }

    private static int jitterLifetime(LightningConfig config, Random rand) {
        int base = Math.max(1, config.getDurationTicks());
        float jitter = Mth.clamp(config.getLifetimeJitter(), 0.0F, 1.0F);
        if (jitter <= 0.0F) return base;
        float factor = 1.0F + (rand.nextFloat() * 2.0F - 1.0F) * jitter;
        return Math.max(1, Math.round(base * factor));
    }

    private static float jitterThickness(LightningConfig config, Random rand) {
        float jitter = Mth.clamp(config.getThicknessJitter(), 0.0F, 1.0F);
        if (jitter <= 0.0F) return 1.0F;
        return Math.max(0.15F, 1.0F + (rand.nextFloat() * 2.0F - 1.0F) * jitter);
    }

    private static void renderSingleBolt(
            Vec3 start, Vec3 end, LightningConfig config, long seed,
            float ageTicks, int durationTicks, float instanceThicknessScale, Vec3 camPos,
            VertexConsumer consumer
    ) {
        float lifeProgress = Mth.clamp(ageTicks / Math.max(1.0F, durationTicks), 0.0F, 1.0F);
        float alphaMul = 1.0F;
        float thicknessMul = 1.0F;
        float maxDrawFraction = 1.0F;

        int fadeTicks = Math.min(durationTicks, Math.max(1, config.getFadeOutTicks()));
        float fadeStartAge = Math.max(0.0F, durationTicks - fadeTicks);
        float fadeT = ageTicks > fadeStartAge ? Mth.clamp((ageTicks - fadeStartAge) / fadeTicks, 0.0F, 1.0F) : 0.0F;

        switch (config.getFadeMode()) {
            case INSTANT -> {
                if (lifeProgress >= 1.0F) return;
            }
            case FAST_FADE -> alphaMul = 1.0F - fadeT;
            case SHRINK_AND_FADE -> {
                alphaMul = 1.0F - fadeT;
                thicknessMul = 1.0F - fadeT * 0.85F;
            }
            case TRAVEL_AND_FADE -> {
                int travel = Math.max(1, config.getTravelTicks());
                maxDrawFraction = Mth.clamp(ageTicks / travel, 0.0F, 1.0F);
                alphaMul = 1.0F - fadeT;
                thicknessMul = 1.0F - fadeT * 0.85F;
            }
        }

        if (alphaMul <= 0.01F || maxDrawFraction <= 0.001F) return;

        List<LightningBoltGenerator.SegmentChain> chains = LightningBoltGenerator.generateBolt(start, end, config, seed);
        int outer = config.getOuterColor();
        int outerR = (outer >> 16) & 0xFF;
        int outerG = (outer >> 8) & 0xFF;
        int outerB = outer & 0xFF;

        for (LightningBoltGenerator.SegmentChain chain : chains) {
            float chainAlpha = alphaMul * chain.alphaScale();
            float chainThickness = config.getThickness() * instanceThicknessScale * thicknessMul * chain.thicknessScale();
            if (chainAlpha <= 0.01F || chainThickness <= 1.0E-4F) continue;

            emitChainRibbon(
                    chain.points(), maxDrawFraction,
                    chainThickness, config.getStartTaper(), config.getEndTaper(),
                    outerR, outerG, outerB, Mth.clamp(Math.round(chainAlpha * 255.0F), 0, 255),
                    camPos, consumer
            );
        }
    }

    private static void emitChainRibbon(
            List<Vec3> points,
            float maxDrawFraction,
            float halfWidth,
            float startTaper,
            float endTaper,
            int r, int g, int b, int a,
            Vec3 camPos,
            VertexConsumer consumer
    ) {
        int totalSegments = points.size() - 1;
        if (totalSegments <= 0) return;

        int maxVisibleSegments = maxDrawFraction >= 0.999F
                ? totalSegments
                : Math.max(1, Mth.ceil(totalSegments * maxDrawFraction));

        double cx = camPos.x, cy = camPos.y, cz = camPos.z;
        int pointCount = Math.min(points.size(), maxVisibleSegments + 1);

        double[] sx = new double[pointCount];
        double[] sy = new double[pointCount];
        double[] sz = new double[pointCount];
        double[] nx = new double[pointCount];
        double[] ny = new double[pointCount];
        double[] nz = new double[pointCount];

        for (int i = 0; i < pointCount; i++) {
            Vec3 p = points.get(i);
            sx[i] = p.x - cx;
            sy[i] = p.y - cy;
            sz[i] = p.z - cz;
        }

        for (int i = 0; i < pointCount; i++) {
            double tx, ty, tz;
            if (i == 0) {
                tx = sx[1] - sx[0]; ty = sy[1] - sy[0]; tz = sz[1] - sz[0];
            } else if (i == pointCount - 1) {
                tx = sx[i] - sx[i - 1]; ty = sy[i] - sy[i - 1]; tz = sz[i] - sz[i - 1];
            } else {
                tx = sx[i + 1] - sx[i - 1]; ty = sy[i + 1] - sy[i - 1]; tz = sz[i + 1] - sz[i - 1];
            }
            double vx = -sx[i], vy = -sy[i], vz = -sz[i];
            double px = ty * vz - tz * vy;
            double py = tz * vx - tx * vz;
            double pz = tx * vy - ty * vx;
            double lenSq = px * px + py * py + pz * pz;
            if (lenSq > 1.0E-8) {
                double inv = 1.0 / Math.sqrt(lenSq);
                nx[i] = px * inv;
                ny[i] = py * inv;
                nz[i] = pz * inv;
            } else {
                nx[i] = 1.0;
                ny[i] = 0.0;
                nz[i] = 0.0;
            }
        }

        float invSegs = 1.0F / totalSegments;
        for (int i = 0; i < pointCount - 1; i++) {
            float u0 = i * invSegs;
            float u1 = (i + 1) * invSegs;
            float w0 = halfWidth * taperFactor(u0, startTaper, endTaper);
            float w1 = halfWidth * taperFactor(u1, startTaper, endTaper);

            float x0 = (float) sx[i], y0 = (float) sy[i], z0 = (float) sz[i];
            float x1 = (float) sx[i + 1], y1 = (float) sy[i + 1], z1 = (float) sz[i + 1];
            float ox0 = (float) nx[i] * w0, oy0 = (float) ny[i] * w0, oz0 = (float) nz[i] * w0;
            float ox1 = (float) nx[i + 1] * w1, oy1 = (float) ny[i + 1] * w1, oz1 = (float) nz[i + 1] * w1;

            emitRibbonQuad(consumer, x0, y0, z0, x1, y1, z1, ox0, oy0, oz0, ox1, oy1, oz1, u0, u1, r, g, b, a);
        }
    }

    private static float taperFactor(float progress, float startTaper, float endTaper) {
        float factor = 1.0F;
        if (startTaper > 0.001F && progress < startTaper) {
            factor = Math.min(factor, 0.2F + 0.8F * (progress / startTaper));
        }
        if (endTaper > 0.001F && progress > (1.0F - endTaper)) {
            factor = Math.min(factor, 0.2F + 0.8F * ((1.0F - progress) / endTaper));
        }
        return factor;
    }

    private static void emitRibbonQuad(
            VertexConsumer consumer,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float ox0, float oy0, float oz0,
            float ox1, float oy1, float oz1,
            float u0, float u1,
            int r, int g, int b, int a
    ) {
        consumer.addVertex(x0 - ox0, y0 - oy0, z0 - oz0).setColor(r, g, b, a).setUv(u0, 0.0F);
        consumer.addVertex(x0 + ox0, y0 + oy0, z0 + oz0).setColor(r, g, b, a).setUv(u0, 1.0F);
        consumer.addVertex(x1 + ox1, y1 + oy1, z1 + oz1).setColor(r, g, b, a).setUv(u1, 1.0F);
        consumer.addVertex(x1 - ox1, y1 - oy1, z1 - oz1).setColor(r, g, b, a).setUv(u1, 0.0F);
    }

    private static ShaderEffect buildCoreEffect(LightningConfig config, LightningInstance instance) {
        if (instance.getCustomShaderEffect() instanceof ShaderEffect custom) {
            return custom;
        }
        int core = config.getCoreColor();
        float cr = ((core >> 16) & 0xFF) / 255.0F;
        float cg = ((core >> 8) & 0xFF) / 255.0F;
        float cb = (core & 0xFF) / 255.0F;

        ShaderEffect base = Shaders.LIGHTNING.effect().cull(false);
        base = config.isAdditive() ? base.additive() : base.translucent();

        return base
                .uniform("CoreColor", cr, cg, cb, 1.0F)
                .uniform("EdgeSharpness", config.getEdgeSharpness())
                .uniform("CoreRatio", config.getCoreRatio())
                .cacheKey(new LightningCacheKey(core, config.getEdgeSharpness(), config.getCoreRatio(), config.isAdditive(), false, 0.0F, 0.0F));
    }

    private static ShaderEffect buildBloomEffect(LightningConfig config) {
        if (!config.isBloomEnabled() || config.getBloomIntensity() <= 0.0F) {
            return null;
        }
        int core = config.getCoreColor();
        float cr = ((core >> 16) & 0xFF) / 255.0F;
        float cg = ((core >> 8) & 0xFF) / 255.0F;
        float cb = (core & 0xFF) / 255.0F;

        return Shaders.LIGHTNING.effect()
                .additive()
                .cull(false)
                .chain(Shaders.BLOOM)
                .intensity(config.getBloomIntensity())
                .param(BloomShader.SPREAD, config.getBloomSpread())
                .uniform("CoreColor", cr, cg, cb, 1.0F)
                .uniform("EdgeSharpness", config.getEdgeSharpness())
                .uniform("CoreRatio", config.getCoreRatio())
                .cacheKey(new LightningCacheKey(core, config.getEdgeSharpness(), config.getCoreRatio(), config.isAdditive(), true, config.getBloomIntensity(), config.getBloomSpread()));
    }
}
