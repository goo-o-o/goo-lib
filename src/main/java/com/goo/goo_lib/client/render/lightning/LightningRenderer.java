package com.goo.goo_lib.client.render.lightning;

import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.builtin.BloomShader;
import com.goo.goo_lib.client.shader.builtin.Shaders;
import com.goo.goo_lib.util.lightning.LightningConfig;
import com.goo.goo_lib.util.lightning.LightningInstance;
import com.goo.goo_lib.util.lightning.LightningRenderMode;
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

    private record Cuboid3DCacheKey(
            boolean additive, boolean bloom, float bloomIntensity, float bloomSpread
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
        boolean is3D = config.getRenderMode() == LightningRenderMode.CUBOID_3D;

        ShaderEffect coreEffect = is3D ? build3DCoreEffect(config, instance) : buildCoreEffect(config, instance);
        RenderType coreType = coreEffect.resolveRenderType(null, null, RenderSpace.WORLD);
        VertexConsumer coreConsumer = coreEffect.getTargetBufferSource(RenderSpace.WORLD).getBuffer(coreType);
        renderInstancePass(instance, level, camPos, partialTick, coreConsumer);

        ShaderEffect bloomEffect = is3D ? build3DBloomEffect(config) : buildBloomEffect(config);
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
        boolean is3D = config.getRenderMode() == LightningRenderMode.CUBOID_3D;
        int outer = config.getOuterColor();
        int outerR = (outer >> 16) & 0xFF;
        int outerG = (outer >> 8) & 0xFF;
        int outerB = outer & 0xFF;

        int core = config.getCoreColor();
        int coreR = (core >> 16) & 0xFF;
        int coreG = (core >> 8) & 0xFF;
        int coreB = core & 0xFF;
        float coreRatio = Mth.clamp(config.getCoreRatio(), 0.0F, 1.0F);

        for (LightningBoltGenerator.SegmentChain chain : chains) {
            float chainAlpha = alphaMul * chain.alphaScale();
            float chainThickness = config.getThickness() * instanceThicknessScale * thicknessMul * chain.thicknessScale();
            if (chainAlpha <= 0.01F || chainThickness <= 1.0E-4F) continue;

            int a = Mth.clamp(Math.round(chainAlpha * 255.0F), 0, 255);
            if (is3D) {
                emitChainCuboid3D(
                        chain.points(), maxDrawFraction,
                        chainThickness, config.getStartTaper(), config.getEndTaper(),
                        coreRatio, coreR, coreG, coreB, outerR, outerG, outerB, a,
                        camPos, consumer
                );
            } else {
                emitChainRibbon(
                        chain.points(), maxDrawFraction,
                        chainThickness, config.getStartTaper(), config.getEndTaper(),
                        outerR, outerG, outerB, a,
                        camPos, consumer
                );
            }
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

    private static void emitChainCuboid3D(
            List<Vec3> points,
            float maxDrawFraction,
            float halfWidth,
            float startTaper,
            float endTaper,
            float coreRatio,
            int coreR, int coreG, int coreB,
            int outerR, int outerG, int outerB,
            int a,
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
        if (pointCount < 2) return;

        double[] sx = new double[pointCount];
        double[] sy = new double[pointCount];
        double[] sz = new double[pointCount];
        double[] tx = new double[pointCount];
        double[] ty = new double[pointCount];
        double[] tz = new double[pointCount];
        double[] rx = new double[pointCount];
        double[] ry = new double[pointCount];
        double[] rz = new double[pointCount];
        double[] ux = new double[pointCount];
        double[] uy = new double[pointCount];
        double[] uz = new double[pointCount];

        for (int i = 0; i < pointCount; i++) {
            Vec3 p = points.get(i);
            sx[i] = p.x - cx;
            sy[i] = p.y - cy;
            sz[i] = p.z - cz;
        }

        // Unit tangents along the polyline
        for (int i = 0; i < pointCount; i++) {
            double dx, dy, dz;
            if (i == 0) {
                dx = sx[1] - sx[0]; dy = sy[1] - sy[0]; dz = sz[1] - sz[0];
            } else if (i == pointCount - 1) {
                dx = sx[i] - sx[i - 1]; dy = sy[i] - sy[i - 1]; dz = sz[i] - sz[i - 1];
            } else {
                dx = sx[i + 1] - sx[i - 1]; dy = sy[i + 1] - sy[i - 1]; dz = sz[i + 1] - sz[i - 1];
            }
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len > 1.0E-6) {
                tx[i] = dx / len; ty[i] = dy / len; tz[i] = dz / len;
            } else {
                tx[i] = 0.0; ty[i] = 1.0; tz[i] = 0.0;
            }
        }

        // Parallel-transport right-handed frame (R x U = T) to avoid twisting on vertical segments
        for (int i = 0; i < pointCount; i++) {
            double rvx, rvy, rvz;
            if (i == 0) {
                double refX = Math.abs(ty[0]) < 0.99 ? 0.0 : 1.0;
                double refY = Math.abs(ty[0]) < 0.99 ? 1.0 : 0.0;
                double refZ = 0.0;
                rvx = refY * tz[0] - refZ * ty[0];
                rvy = refZ * tx[0] - refX * tz[0];
                rvz = refX * ty[0] - refY * tx[0];
            } else {
                double dot = rx[i - 1] * tx[i] + ry[i - 1] * ty[i] + rz[i - 1] * tz[i];
                rvx = rx[i - 1] - tx[i] * dot;
                rvy = ry[i - 1] - ty[i] * dot;
                rvz = rz[i - 1] - tz[i] * dot;
                if (rvx * rvx + rvy * rvy + rvz * rvz < 1.0E-8) {
                    double refX = Math.abs(ty[i]) < 0.99 ? 0.0 : 1.0;
                    double refY = Math.abs(ty[i]) < 0.99 ? 1.0 : 0.0;
                    double refZ = 0.0;
                    rvx = refY * tz[i] - refZ * ty[i];
                    rvy = refZ * tx[i] - refX * tz[i];
                    rvz = refX * ty[i] - refY * tx[i];
                }
            }
            double rLen = Math.sqrt(rvx * rvx + rvy * rvy + rvz * rvz);
            double invR = rLen > 1.0E-8 ? 1.0 / rLen : 1.0;
            rx[i] = rvx * invR;
            ry[i] = rvy * invR;
            rz[i] = rvz * invR;

            // U = T x R so that R x U = T
            double uvx = ty[i] * rz[i] - tz[i] * ry[i];
            double uvy = tz[i] * rx[i] - tx[i] * rz[i];
            double uvz = tx[i] * ry[i] - ty[i] * rx[i];
            double uLen = Math.sqrt(uvx * uvx + uvy * uvy + uvz * uvz);
            double invU = uLen > 1.0E-8 ? 1.0 / uLen : 1.0;
            ux[i] = uvx * invU;
            uy[i] = uvy * invU;
            uz[i] = uvz * invU;
        }

        float invSegs = 1.0F / totalSegments;
        float[] wOuter = new float[pointCount];
        float[] wCore = new float[pointCount];
        for (int i = 0; i < pointCount; i++) {
            float w = halfWidth * taperFactor(i * invSegs, startTaper, endTaper);
            wOuter[i] = w;
            wCore[i] = w * coreRatio;
        }

        if (coreRatio <= 0.001F) {
            emitSquareTube(consumer, pointCount, sx, sy, sz, tx, ty, tz, rx, ry, rz, ux, uy, uz, wOuter, 0.0F, 0.0F, outerR, outerG, outerB, a, false);
        } else if (coreRatio >= 0.999F) {
            emitSquareTube(consumer, pointCount, sx, sy, sz, tx, ty, tz, rx, ry, rz, ux, uy, uz, wCore, 0.0F, 0.0F, coreR, coreG, coreB, a, false);
        } else {
            // Inverted-hull outline first, then solid inner core
            float startExt = wOuter[0] - wCore[0];
            float endExt = wOuter[pointCount - 1] - wCore[pointCount - 1];
            emitSquareTube(consumer, pointCount, sx, sy, sz, tx, ty, tz, rx, ry, rz, ux, uy, uz, wOuter, startExt, endExt, outerR, outerG, outerB, a, true);
            emitSquareTube(consumer, pointCount, sx, sy, sz, tx, ty, tz, rx, ry, rz, ux, uy, uz, wCore, 0.0F, 0.0F, coreR, coreG, coreB, a, false);
        }
    }

    private static void emitSquareTube(
            VertexConsumer consumer,
            int pointCount,
            double[] sx, double[] sy, double[] sz,
            double[] tx, double[] ty, double[] tz,
            double[] rx, double[] ry, double[] rz,
            double[] ux, double[] uy, double[] uz,
            float[] widths,
            float startCapExtension,
            float endCapExtension,
            int r, int g, int b, int a,
            boolean inverted
    ) {
        float[] c0x = new float[pointCount], c0y = new float[pointCount], c0z = new float[pointCount];
        float[] c1x = new float[pointCount], c1y = new float[pointCount], c1z = new float[pointCount];
        float[] c2x = new float[pointCount], c2y = new float[pointCount], c2z = new float[pointCount];
        float[] c3x = new float[pointCount], c3y = new float[pointCount], c3z = new float[pointCount];

        for (int i = 0; i < pointCount; i++) {
            double px = sx[i], py = sy[i], pz = sz[i];
            if (i == 0 && startCapExtension > 0.0F) {
                px -= tx[0] * startCapExtension;
                py -= ty[0] * startCapExtension;
                pz -= tz[0] * startCapExtension;
            } else if (i == pointCount - 1 && endCapExtension > 0.0F) {
                px += tx[i] * endCapExtension;
                py += ty[i] * endCapExtension;
                pz += tz[i] * endCapExtension;
            }

            float w = widths[i];
            float rwx = (float) rx[i] * w, rwy = (float) ry[i] * w, rwz = (float) rz[i] * w;
            float uwx = (float) ux[i] * w, uwy = (float) uy[i] * w, uwz = (float) uz[i] * w;
            float fx = (float) px, fy = (float) py, fz = (float) pz;

            c0x[i] = fx - rwx - uwx; c0y[i] = fy - rwy - uwy; c0z[i] = fz - rwz - uwz;
            c1x[i] = fx + rwx - uwx; c1y[i] = fy + rwy - uwy; c1z[i] = fz + rwz - uwz;
            c2x[i] = fx + rwx + uwx; c2y[i] = fy + rwy + uwy; c2z[i] = fz + rwz + uwz;
            c3x[i] = fx - rwx + uwx; c3y[i] = fy - rwy + uwy; c3z[i] = fz - rwz + uwz;
        }

        for (int i = 0; i < pointCount - 1; i++) {
            int j = i + 1;
            emitSolidQuad(consumer, c0x[i], c0y[i], c0z[i], c1x[i], c1y[i], c1z[i], c1x[j], c1y[j], c1z[j], c0x[j], c0y[j], c0z[j], r, g, b, a, inverted);
            emitSolidQuad(consumer, c1x[i], c1y[i], c1z[i], c2x[i], c2y[i], c2z[i], c2x[j], c2y[j], c2z[j], c1x[j], c1y[j], c1z[j], r, g, b, a, inverted);
            emitSolidQuad(consumer, c2x[i], c2y[i], c2z[i], c3x[i], c3y[i], c3z[i], c3x[j], c3y[j], c3z[j], c2x[j], c2y[j], c2z[j], r, g, b, a, inverted);
            emitSolidQuad(consumer, c3x[i], c3y[i], c3z[i], c0x[i], c0y[i], c0z[i], c0x[j], c0y[j], c0z[j], c3x[j], c3y[j], c3z[j], r, g, b, a, inverted);
        }

        // Start & end caps
        emitSolidQuad(consumer, c0x[0], c0y[0], c0z[0], c3x[0], c3y[0], c3z[0], c2x[0], c2y[0], c2z[0], c1x[0], c1y[0], c1z[0], r, g, b, a, inverted);
        int last = pointCount - 1;
        emitSolidQuad(consumer, c0x[last], c0y[last], c0z[last], c1x[last], c1y[last], c1z[last], c2x[last], c2y[last], c2z[last], c3x[last], c3y[last], c3z[last], r, g, b, a, inverted);
    }

    private static void emitSolidQuad(
            VertexConsumer consumer,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            boolean inverted
    ) {
        if (inverted) {
            consumer.addVertex(x0, y0, z0).setColor(r, g, b, a).setUv(0.0F, 0.0F);
            consumer.addVertex(x3, y3, z3).setColor(r, g, b, a).setUv(0.0F, 0.0F);
            consumer.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(0.0F, 0.0F);
            consumer.addVertex(x1, y1, z1).setColor(r, g, b, a).setUv(0.0F, 0.0F);
        } else {
            consumer.addVertex(x0, y0, z0).setColor(r, g, b, a).setUv(0.0F, 0.0F);
            consumer.addVertex(x1, y1, z1).setColor(r, g, b, a).setUv(0.0F, 0.0F);
            consumer.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(0.0F, 0.0F);
            consumer.addVertex(x3, y3, z3).setColor(r, g, b, a).setUv(0.0F, 0.0F);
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

    private static ShaderEffect build3DCoreEffect(LightningConfig config, LightningInstance instance) {
        if (instance.getCustomShaderEffect() instanceof ShaderEffect custom) {
            return custom;
        }
        ShaderEffect base = Shaders.PASSTHROUGH.effect()
                .cull(true)
                .uniform("UseTexture", 0);
        base = config.isAdditive() ? base.additive() : base.translucent();
        return base.cacheKey(new Cuboid3DCacheKey(config.isAdditive(), false, 0.0F, 0.0F));
    }

    private static ShaderEffect build3DBloomEffect(LightningConfig config) {
        if (!config.isBloomEnabled() || config.getBloomIntensity() <= 0.0F) {
            return null;
        }
        return Shaders.PASSTHROUGH.effect()
                .additive()
                .cull(true)
                .uniform("UseTexture", 0)
                .chain(Shaders.BLOOM)
                .intensity(config.getBloomIntensity())
                .param(BloomShader.SPREAD, config.getBloomSpread())
                .cacheKey(new Cuboid3DCacheKey(config.isAdditive(), true, config.getBloomIntensity(), config.getBloomSpread()));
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
