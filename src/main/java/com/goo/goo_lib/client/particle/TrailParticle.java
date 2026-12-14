package com.goo.goo_lib.client.particle;

import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.goo.goo_lib.client.shader.builtin.Shaders;
import com.goo.goo_lib.client.shader.runtime.ShaderManager;
import com.mojang.blaze3d.vertex.VertexConsumer;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

@OnlyIn(Dist.CLIENT)
@Getter
@Setter
public class TrailParticle extends TextureSheetParticle {
    protected final Deque<TailNode> rawTails = new ArrayDeque<>();
    protected final float minVertexDistance;
    protected final boolean smoothInterpolation;
    @Nullable
    protected final Integer entityId;
    protected boolean bloomEnabled;
    protected float bloomIntensity;
    @Nullable
    protected ShaderEffect customShaderEffect;
    protected int nodeMaxLife;
    protected float width;
    protected int subdivisionIterations = 2;

    // Reusable primitive scratch buffers to achieve zero heap allocations per frame in render()
    private float[] bufX = new float[64];
    private float[] bufY = new float[64];
    private float[] bufZ = new float[64];
    private float[] swapX = new float[64];
    private float[] swapY = new float[64];
    private float[] swapZ = new float[64];
    private float[] distances = new float[64];
    private float[] normX = new float[64];
    private float[] normY = new float[64];
    private float[] normZ = new float[64];

    public TrailParticle(ClientLevel level, double x, double y, double z,
                         double xSpeed, double ySpeed, double zSpeed,
                         @Nullable Integer entityId, float minVertexDistance, float width, boolean smooth,
                         boolean bloomEnabled, SpriteSet spriteSet) {
        this(level, x, y, z, xSpeed, ySpeed, zSpeed, entityId, minVertexDistance, width, smooth,
                bloomEnabled, bloomEnabled ? 0.35F : 0.0F, spriteSet);
    }

    public TrailParticle(ClientLevel level, double x, double y, double z,
                         double xSpeed, double ySpeed, double zSpeed,
                         @Nullable Integer entityId, float minVertexDistance, float width, boolean smooth,
                         boolean bloomEnabled, float bloomIntensity, SpriteSet spriteSet) {
        super(level, x, y, z, xSpeed, ySpeed, zSpeed);
        this.minVertexDistance = minVertexDistance;
        this.smoothInterpolation = smooth;
        this.entityId = entityId;
        this.bloomEnabled = bloomEnabled || bloomIntensity > 0.0F;
        this.bloomIntensity = bloomIntensity > 0.0F ? Mth.clamp(bloomIntensity, 0.0F, 1.0F) : (bloomEnabled ? 0.35F : 0.0F);
        this.nodeMaxLife = 100;
        this.width = width;
        this.rCol = 1.0f;
        this.gCol = 0.0f;
        this.bCol = 0.0f;
        this.alpha = 1.0f;
        this.xo = x;
        this.yo = y;
        this.zo = z;
        this.setLifetime(1000);

        this.setSpriteFromAge(spriteSet);

        this.rawTails.addFirst(new TailNode((float) x, (float) y, (float) z, this.nodeMaxLife, this.nodeMaxLife));
    }

    @Override
    public @NotNull ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public @NotNull net.minecraft.world.phys.AABB getRenderBoundingBox(float partialTicks) {
        // Trail ribbons can extend far beyond the particle head's 1x1 bounding box
        return net.minecraft.world.phys.AABB.INFINITE;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;

        // Tick node lifetimes
        for (TailNode node : rawTails) {
            node.life--;
        }

        // Remove expired nodes
        while (!rawTails.isEmpty() && rawTails.peekLast().life <= 0) {
            rawTails.removeLast();
        }

        boolean entityValid = false;

        if (entityId != null) {
            Entity entity = level.getEntity(entityId);
            if (entity != null && entity.isAlive()) {
                entityValid = true;
                this.setPos(entity.getX(), entity.getY(0.5), entity.getZ());
            }
        } else {
            this.move(this.xd, this.yd, this.zd);
        }

        // Check if tracking particle should stop producing new nodes
        boolean entityLost = (entityId != null && !entityValid);
        boolean expired = this.age++ >= this.lifetime || entityLost;

        // Add new nodes only if entity/particle is active
        if (!expired) {
            float lx = (float) this.xo;
            float ly = (float) this.yo;
            float lz = (float) this.zo;

            if (rawTails.isEmpty()) {
                rawTails.addFirst(new TailNode(lx, ly, lz, this.nodeMaxLife, this.nodeMaxLife));
            } else {
                TailNode first = rawTails.peekFirst();
                if (first.distanceSquared(lx, ly, lz) >= minVertexDistance * minVertexDistance) {
                    rawTails.addFirst(new TailNode(lx, ly, lz, this.nodeMaxLife, this.nodeMaxLife));
                }
            }
        } else if (rawTails.isEmpty()) {
            // Remove particle when generation stops and all remaining nodes decay
            this.remove();
        }
    }

    public float getWidthAtProgress(float progress, float partialTicks) {
        float capThreshold = 0.15F;

        if (progress < capThreshold) {
            float x = progress / capThreshold;
            float dx = 1.0f - x;
            return Mth.sqrt(1.0f - (dx * dx)) * width;
        }

        return Math.max(0.0f, ((1.0f - progress) / (1.0f - capThreshold)) * width);
    }

    public int getColorAtProgress(float progress, float partialTicks) {
        int rgb = Mth.hsvToRgb(progress, 1.0f, 1.0f);
        int alphaInt = (int) ((1.0f - progress) * 255.0f * this.alpha) + (int) (155.0f * this.alpha);

        return FastColor.ARGB32.color(
                Mth.clamp(alphaInt, 0, 255),
                FastColor.ARGB32.red(rgb),
                FastColor.ARGB32.green(rgb),
                FastColor.ARGB32.blue(rgb)
        );
    }

    @Nullable
    protected VertexConsumer resolveEffectConsumer() {
        ShaderEffect effect = null;
        if (this.customShaderEffect != null) {
            effect = this.customShaderEffect
                    .texture(TextureAtlas.LOCATION_PARTICLES)
                    .cull(false)
                    .polygonOffset(false);
        } else if (this.bloomEnabled && this.bloomIntensity > 0.0F) {
            effect = Shaders.bloom(this.bloomIntensity)
                    .texture(TextureAtlas.LOCATION_PARTICLES)
                    .cull(false)
                    .polygonOffset(false);
        }
        if (effect == null) {
            return null;
        }
        // Defer BufferSource.getBuffer() until AFTER_PARTICLES so calling getBuffer()
        // when multiple trail particles have different bloom intensities NEVER triggers
        // an immediate BufferSource.endBatch() in the middle of ParticleEngine.render()!
        return ShaderManager.deferWorldEffectBuffer(effect);
    }

    @Override
    public void render(@NotNull VertexConsumer buffer, @NotNull Camera camera, float partialTicks) {
        int rawSize = this.rawTails.size();
        if (rawSize == 0) return;

        com.mojang.blaze3d.systems.RenderSystem.disableCull();

        Vec3 camPos = camera.getPosition();
        float cx = (float) camPos.x;
        float cy = (float) camPos.y;
        float cz = (float) camPos.z;

        // 1. Collect camera-relative control points into primitive buffers
        int maxRawNodes = rawSize + 1;
        ensureCapacity(maxRawNodes);

        int count = 0;
        if (this.age < this.lifetime) {
            float hx, hy, hz;
            Entity entity = this.entityId != null ? this.level.getEntity(this.entityId) : null;
            if (entity != null) {
                Vec3 ep = entity.getPosition(partialTicks);
                hx = (float) ep.x;
                hy = (float) ep.y + entity.getBbHeight() * 0.5F;
                hz = (float) ep.z;
            } else {
                hx = (float) Mth.lerp(partialTicks, this.xo, this.x);
                hy = (float) Mth.lerp(partialTicks, this.yo, this.y);
                hz = (float) Mth.lerp(partialTicks, this.zo, this.z);
            }
            bufX[0] = hx - cx;
            bufY[0] = hy - cy;
            bufZ[0] = hz - cz;
            count = 1;
        }

        for (TailNode node : this.rawTails) {
            float rx = node.x - cx;
            float ry = node.y - cy;
            float rz = node.z - cz;

            if (count > 0) {
                float dx = rx - bufX[count - 1];
                float dy = ry - bufY[count - 1];
                float dz = rz - bufZ[count - 1];
                if (dx * dx + dy * dy + dz * dz < 1.0E-4F) {
                    continue;
                }
            }

            bufX[count] = rx;
            bufY[count] = ry;
            bufZ[count] = rz;
            count++;
        }

        if (count < 2) return;

        // 2. Zero-allocation Chaikin corner-cutting subdivision
        if (this.smoothInterpolation && count > 2 && this.subdivisionIterations > 0) {
            count = subdividePathInPlace(count, this.subdivisionIterations);
        }

        // 3. Compute cumulative arc-length distances
        float totalDistance = 0.0F;
        distances[0] = 0.0F;
        for (int i = 1; i < count; i++) {
            float dx = bufX[i] - bufX[i - 1];
            float dy = bufY[i] - bufY[i - 1];
            float dz = bufZ[i] - bufZ[i - 1];
            totalDistance += Mth.sqrt(dx * dx + dy * dy + dz * dz);
            distances[i] = totalDistance;
        }

        if (totalDistance < 1.0E-4F) return;

        // 4. Compute camera-facing ribbon normals
        computeNormals(count);

        // 5. Emit ribbon quads
        VertexConsumer effectConsumer = resolveEffectConsumer();
        int packedLight = getLightColor(partialTicks);
        float minU = this.sprite.getU0();
        float maxU = this.sprite.getU1();
        float v0 = this.sprite.getV0();
        float v1 = this.sprite.getV1();

        float invTotalDist = 1.0F / totalDistance;
        float progress1 = 0.0F;
        float halfW1 = this.getWidthAtProgress(0.0F, partialTicks) * 0.5F;
        int col1 = this.getColorAtProgress(0.0F, partialTicks);
        float ox1 = normX[0] * halfW1;
        float oy1 = normY[0] * halfW1;
        float oz1 = normZ[0] * halfW1;

        for (int i = 0; i < count - 1; i++) {
            float progress2 = distances[i + 1] * invTotalDist;
            float halfW2 = this.getWidthAtProgress(progress2, partialTicks) * 0.5F;
            int col2 = this.getColorAtProgress(progress2, partialTicks);
            float ox2 = normX[i + 1] * halfW2;
            float oy2 = normY[i + 1] * halfW2;
            float oz2 = normZ[i + 1] * halfW2;

            float x1 = bufX[i], y1 = bufY[i], z1 = bufZ[i];
            float x2 = bufX[i + 1], y2 = bufY[i + 1], z2 = bufZ[i + 1];
            float u0 = Mth.lerp(progress1, minU, maxU);
            float u1 = Mth.lerp(progress2, minU, maxU);

            emitRibbonQuad(buffer, x1, y1, z1, x2, y2, z2, ox1, oy1, oz1, ox2, oy2, oz2, col1, col2, u0, u1, v0, v1, packedLight);
            if (effectConsumer != null) {
                emitRibbonQuad(effectConsumer, x1, y1, z1, x2, y2, z2, ox1, oy1, oz1, ox2, oy2, oz2, col1, col2, u0, u1, v0, v1, packedLight);
            }

            progress1 = progress2;
            col1 = col2;
            ox1 = ox2;
            oy1 = oy2;
            oz1 = oz2;
        }
    }

    private void ensureCapacity(int required) {
        if (bufX.length >= required) return;
        int newCap = Math.max(required, bufX.length * 2);
        bufX = Arrays.copyOf(bufX, newCap);
        bufY = Arrays.copyOf(bufY, newCap);
        bufZ = Arrays.copyOf(bufZ, newCap);
        swapX = Arrays.copyOf(swapX, newCap);
        swapY = Arrays.copyOf(swapY, newCap);
        swapZ = Arrays.copyOf(swapZ, newCap);
        distances = Arrays.copyOf(distances, newCap);
        normX = Arrays.copyOf(normX, newCap);
        normY = Arrays.copyOf(normY, newCap);
        normZ = Arrays.copyOf(normZ, newCap);
    }

    private int subdividePathInPlace(int count, int iterations) {
        int maxSubdivided = count;
        for (int iter = 0; iter < iterations; iter++) {
            maxSubdivided = (maxSubdivided - 1) * 2 + 2;
        }
        ensureCapacity(maxSubdivided);

        int curCount = count;
        for (int iter = 0; iter < iterations; iter++) {
            int nextIdx = 0;
            swapX[nextIdx] = bufX[0];
            swapY[nextIdx] = bufY[0];
            swapZ[nextIdx] = bufZ[0];
            nextIdx++;

            for (int i = 0; i < curCount - 1; i++) {
                float x0 = bufX[i], y0 = bufY[i], z0 = bufZ[i];
                float x1 = bufX[i + 1], y1 = bufY[i + 1], z1 = bufZ[i + 1];

                swapX[nextIdx] = 0.75F * x0 + 0.25F * x1;
                swapY[nextIdx] = 0.75F * y0 + 0.25F * y1;
                swapZ[nextIdx] = 0.75F * z0 + 0.25F * z1;
                nextIdx++;

                swapX[nextIdx] = 0.25F * x0 + 0.75F * x1;
                swapY[nextIdx] = 0.25F * y0 + 0.75F * y1;
                swapZ[nextIdx] = 0.25F * z0 + 0.75F * z1;
                nextIdx++;
            }

            swapX[nextIdx] = bufX[curCount - 1];
            swapY[nextIdx] = bufY[curCount - 1];
            swapZ[nextIdx] = bufZ[curCount - 1];
            nextIdx++;

            // Swap primitive buffers without copying
            float[] tx = bufX, ty = bufY, tz = bufZ;
            bufX = swapX; bufY = swapY; bufZ = swapZ;
            swapX = tx; swapY = ty; swapZ = tz;
            curCount = nextIdx;
        }
        return curCount;
    }

    private void computeNormals(int count) {
        for (int i = 0; i < count; i++) {
            float tx, ty, tz;
            if (i == 0) {
                tx = bufX[1] - bufX[0];
                ty = bufY[1] - bufY[0];
                tz = bufZ[1] - bufZ[0];
            } else if (i == count - 1) {
                tx = bufX[count - 1] - bufX[count - 2];
                ty = bufY[count - 1] - bufY[count - 2];
                tz = bufZ[count - 1] - bufZ[count - 2];
            } else {
                float dx1 = bufX[i] - bufX[i - 1];
                float dy1 = bufY[i] - bufY[i - 1];
                float dz1 = bufZ[i] - bufZ[i - 1];
                float len1 = Mth.sqrt(dx1 * dx1 + dy1 * dy1 + dz1 * dz1);
                if (len1 > 1.0E-6F) {
                    dx1 /= len1; dy1 /= len1; dz1 /= len1;
                }

                float dx2 = bufX[i + 1] - bufX[i];
                float dy2 = bufY[i + 1] - bufY[i];
                float dz2 = bufZ[i + 1] - bufZ[i];
                float len2 = Mth.sqrt(dx2 * dx2 + dy2 * dy2 + dz2 * dz2);
                if (len2 > 1.0E-6F) {
                    dx2 /= len2; dy2 /= len2; dz2 /= len2;
                }

                tx = dx1 + dx2;
                ty = dy1 + dy2;
                tz = dz1 + dz2;
            }

            float tLenSq = tx * tx + ty * ty + tz * tz;
            if (tLenSq < 1.0E-6F) {
                tx = 0.0F; ty = 1.0F; tz = 0.0F;
            } else {
                float invTLen = 1.0F / Mth.sqrt(tLenSq);
                tx *= invTLen; ty *= invTLen; tz *= invTLen;
            }

            float vx = -bufX[i], vy = -bufY[i], vz = -bufZ[i];
            float vLenSq = vx * vx + vy * vy + vz * vz;
            if (vLenSq < 1.0E-6F) {
                normX[i] = 0.0F; normY[i] = 1.0F; normZ[i] = 0.0F;
            } else {
                float invVLen = 1.0F / Mth.sqrt(vLenSq);
                vx *= invVLen; vy *= invVLen; vz *= invVLen;

                // Cross product: tangent x toCamera
                float nx = ty * vz - tz * vy;
                float ny = tz * vx - tx * vz;
                float nz = tx * vy - ty * vx;
                float nLenSq = nx * nx + ny * ny + nz * nz;

                if (nLenSq < 1.0E-6F) {
                    // Fallback: (0, 1, 0) x toCamera = (vz, 0, -vx)
                    float fx = vz, fy = 0.0F, fz = -vx;
                    float fLenSq = fx * fx + fz * fz;
                    if (fLenSq < 1.0E-6F) {
                        normX[i] = 1.0F; normY[i] = 0.0F; normZ[i] = 0.0F;
                    } else {
                        float invFLen = 1.0F / Mth.sqrt(fLenSq);
                        normX[i] = fx * invFLen; normY[i] = 0.0F; normZ[i] = fz * invFLen;
                    }
                } else {
                    float invNLen = 1.0F / Mth.sqrt(nLenSq);
                    normX[i] = nx * invNLen; normY[i] = ny * invNLen; normZ[i] = nz * invNLen;
                }
            }
        }
    }

    protected void emitRibbonQuad(
            VertexConsumer consumer,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float ox1, float oy1, float oz1,
            float ox2, float oy2, float oz2,
            int col1, int col2,
            float u0, float u1, float v0, float v1,
            int packedLight
    ) {
        consumer.addVertex(x1 - ox1, y1 - oy1, z1 - oz1)
                .setUv(u0, v0)
                .setColor(col1)
                .setLight(packedLight);

        consumer.addVertex(x1 + ox1, y1 + oy1, z1 + oz1)
                .setUv(u0, v1)
                .setColor(col1)
                .setLight(packedLight);

        consumer.addVertex(x2 + ox2, y2 + oy2, z2 + oz2)
                .setUv(u1, v1)
                .setColor(col2)
                .setLight(packedLight);

        consumer.addVertex(x2 - ox2, y2 - oy2, z2 - oz2)
                .setUv(u1, v0)
                .setColor(col2)
                .setLight(packedLight);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
    }

    protected Vector3f getInterpolatedHead(float partialTicks) {
        double ix = Mth.lerp(partialTicks, this.xo, this.x);
        double iy = Mth.lerp(partialTicks, this.yo, this.y);
        double iz = Mth.lerp(partialTicks, this.zo, this.z);
        return new Vector3f((float) ix, (float) iy, (float) iz);
    }

    protected static final class TailNode {
        public final float x;
        public final float y;
        public final float z;
        public int life;
        public int maxLife;

        public TailNode(float x, float y, float z, int life, int maxLife) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.life = life;
            this.maxLife = maxLife;
        }

        public float distanceSquared(float ox, float oy, float oz) {
            float dx = this.x - ox;
            float dy = this.y - oy;
            float dz = this.z - oz;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    @OnlyIn(Dist.CLIENT)
    public static class Provider implements ParticleProvider<TrailParticleOption> {
        private final SpriteSet spriteSet;

        public Provider(SpriteSet spriteSet) {
            this.spriteSet = spriteSet;
        }

        @Override
        public @Nullable Particle createParticle(
                TrailParticleOption options,
                ClientLevel level,
                double x,
                double y,
                double z,
                double xSpeed,
                double ySpeed,
                double zSpeed
        ) {
            return new TrailParticle(
                    level, x, y, z, xSpeed, ySpeed, zSpeed,
                    options.entityId(), options.minVertexDistance(), options.width(), options.smoothInterpolation(),
                    options.bloom(), options.bloomIntensity(),
                    this.spriteSet
            );
        }
    }
}