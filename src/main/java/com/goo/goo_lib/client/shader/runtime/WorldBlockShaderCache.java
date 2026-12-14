package com.goo.goo_lib.client.shader.runtime;

import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.client.shader.api.ShaderEffect;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tracks chunk sections containing blocks with declarative {@link ShaderEffect}s
 * and caches baked vertex geometry per section for fast world rendering.
 */
@OnlyIn(Dist.CLIENT)
public final class WorldBlockShaderCache {

    private static final Direction[] DIRECTIONS_AND_NULL = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null
    };

    private static final Long2ObjectMap<List<BlockPos>> SECTION_SHADED_BLOCKS =
            Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());
    private static final Long2ObjectMap<List<BakedSectionLayer>> SECTION_BAKED_CACHE =
            Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());
    @Nullable
    private static volatile long[] cachedSectionKeys;

    private WorldBlockShaderCache() {}

    private static final class BakedSectionLayer {
        final RenderType renderType;
        final MultiBufferSource.BufferSource targetSource;
        float[] xs = new float[256], ys = new float[256], zs = new float[256], us = new float[256], vs = new float[256];
        int[] colors = new int[256];
        int vertexCount;

        BakedSectionLayer(RenderType renderType, MultiBufferSource.BufferSource targetSource) {
            this.renderType = renderType;
            this.targetSource = targetSource;
        }

        void add(float x, float y, float z, float u, float v, int argb) {
            if (this.vertexCount == this.xs.length) {
                int newCap = this.xs.length * 2;
                this.xs = Arrays.copyOf(this.xs, newCap);
                this.ys = Arrays.copyOf(this.ys, newCap);
                this.zs = Arrays.copyOf(this.zs, newCap);
                this.us = Arrays.copyOf(this.us, newCap);
                this.vs = Arrays.copyOf(this.vs, newCap);
                this.colors = Arrays.copyOf(this.colors, newCap);
            }
            int i = this.vertexCount++;
            this.xs[i] = x;
            this.ys[i] = y;
            this.zs[i] = z;
            this.us[i] = u;
            this.vs[i] = v;
            this.colors[i] = argb;
        }
    }

    /** Updates the tracked shaded block positions for {@code sectionPos} and invalidates its baked cache. */
    public static void updateSection(SectionPos sectionPos, @Nullable List<BlockPos> shadedPositions) {
        long key = sectionPos.asLong();
        SECTION_BAKED_CACHE.remove(key);
        if (shadedPositions == null || shadedPositions.isEmpty()) {
            SECTION_SHADED_BLOCKS.remove(key);
        } else {
            SECTION_SHADED_BLOCKS.put(key, List.copyOf(shadedPositions));
        }
        cachedSectionKeys = null;
    }

    /** Updates section tracking and invalidates affected baked caches when a block state changes in-world. */
    public static void onBlockChanged(BlockPos pos, BlockState newState) {
        long key = SectionPos.of(pos).asLong();
        SECTION_BAKED_CACHE.remove(key);
        if ((pos.getX() & 15) == 0) SECTION_BAKED_CACHE.remove(SectionPos.of(pos.west()).asLong());
        if ((pos.getX() & 15) == 15) SECTION_BAKED_CACHE.remove(SectionPos.of(pos.east()).asLong());
        if ((pos.getY() & 15) == 0) SECTION_BAKED_CACHE.remove(SectionPos.of(pos.below()).asLong());
        if ((pos.getY() & 15) == 15) SECTION_BAKED_CACHE.remove(SectionPos.of(pos.above()).asLong());
        if ((pos.getZ() & 15) == 0) SECTION_BAKED_CACHE.remove(SectionPos.of(pos.north()).asLong());
        if ((pos.getZ() & 15) == 15) SECTION_BAKED_CACHE.remove(SectionPos.of(pos.south()).asLong());

        boolean hasEffect = ShaderTargetRegistry.hasBlockEffects(newState);
        synchronized (SECTION_SHADED_BLOCKS) {
            List<BlockPos> current = SECTION_SHADED_BLOCKS.get(key);
            if (hasEffect) {
                BlockPos immutable = pos.immutable();
                if (current == null) {
                    SECTION_SHADED_BLOCKS.put(key, List.of(immutable));
                } else if (!current.contains(immutable)) {
                    List<BlockPos> updated = new ArrayList<>(current.size() + 1);
                    updated.addAll(current);
                    updated.add(immutable);
                    SECTION_SHADED_BLOCKS.put(key, List.copyOf(updated));
                }
            } else if (current != null && current.contains(pos)) {
                List<BlockPos> updated = new ArrayList<>(current);
                updated.remove(pos);
                if (updated.isEmpty()) SECTION_SHADED_BLOCKS.remove(key);
                else SECTION_SHADED_BLOCKS.put(key, List.copyOf(updated));
            }
        }
        cachedSectionKeys = null;
    }

    /** Invalidates all baked section vertex caches while preserving tracked block positions. */
    public static void invalidateAll() {
        SECTION_BAKED_CACHE.clear();
    }

    /** Clears all tracked shaded block positions and baked section caches. */
    public static void clearWorldBlocks() {
        SECTION_SHADED_BLOCKS.clear();
        SECTION_BAKED_CACHE.clear();
        cachedSectionKeys = null;
    }

    private static List<BakedSectionLayer> bakeSection(long sectionKey, List<BlockPos> positions, ClientLevel level) {
        Map<RenderType, BakedSectionLayer> layers = new LinkedHashMap<>();
        PoseStack bakePose = new PoseStack();
        int secOriginX = SectionPos.x(sectionKey) << 4;
        int secOriginY = SectionPos.y(sectionKey) << 4;
        int secOriginZ = SectionPos.z(sectionKey) << 4;

        for (BlockPos pos : positions) {
            BlockState state = level.getBlockState(pos);
            List<ShaderEffect> effects = ShaderTargetRegistry.getBlockEffects(state);
            if (effects.isEmpty()) continue;

            int light = LevelRenderer.getLightColor(level, pos);
            bakePose.pushPose();
            bakePose.translate(pos.getX() - secOriginX, pos.getY() - secOriginY, pos.getZ() - secOriginZ);

            for (ShaderEffect effect : effects) {
                ShaderEffect worldBlockEffect = effect.withPolygonOffset(true);
                RenderType shaderType = worldBlockEffect.resolveRenderType(null, InventoryMenu.BLOCK_ATLAS, RenderSpace.WORLD);
                MultiBufferSource.BufferSource targetSource = worldBlockEffect.getTargetBufferSource(RenderSpace.WORLD);
                BakedSectionLayer layer = layers.computeIfAbsent(shaderType, rt -> new BakedSectionLayer(rt, targetSource));

                VertexConsumer collector = new VertexConsumer() {
                    private float cx, cy, cz, cu, cv;
                    private int cColor = 0xFFFFFFFF;

                    @Override
                    public VertexConsumer addVertex(float x, float y, float z) {
                        this.cx = x;
                        this.cy = y;
                        this.cz = z;
                        this.cColor = 0xFFFFFFFF;
                        this.cu = 0.0F;
                        this.cv = 0.0F;
                        return this;
                    }

                    @Override
                    public VertexConsumer setColor(int r, int g, int b, int a) {
                        this.cColor = FastColor.ARGB32.color(a, r, g, b);
                        return this;
                    }

                    @Override
                    public VertexConsumer setUv(float u, float v) {
                        this.cu = u;
                        this.cv = v;
                        return this;
                    }

                    @Override
                    public VertexConsumer setUv1(int u, int v) {
                        return this;
                    }

                    @Override
                    public VertexConsumer setUv2(int u, int v) {
                        return this;
                    }

                    @Override
                    public VertexConsumer setNormal(float x, float y, float z) {
                        layer.add(cx, cy, cz, cu, cv, cColor);
                        return this;
                    }
                };

                collectBlockQuads(state, pos, level, bakePose, collector, light, OverlayTexture.NO_OVERLAY, worldBlockEffect);
            }
            bakePose.popPose();
        }

        List<BakedSectionLayer> result = new ArrayList<>(layers.size());
        for (BakedSectionLayer layer : layers.values()) {
            if (layer.vertexCount > 0) result.add(layer);
        }
        return result;
    }

    /** Emits cached shaded block geometry for visible sections into their respective target buffer sources. */
    public static void renderWorldBlockShaders(RenderLevelStageEvent event) {
        if (SECTION_SHADED_BLOCKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;

        Vec3 camPos = event.getCamera().getPosition();
        Frustum frustum = event.getFrustum();
        Matrix4f baseMatrix = event.getPoseStack().last().pose();

        long[] sectionKeys = cachedSectionKeys;
        if (sectionKeys == null) {
            synchronized (SECTION_SHADED_BLOCKS) {
                sectionKeys = SECTION_SHADED_BLOCKS.keySet().toLongArray();
                cachedSectionKeys = sectionKeys;
            }
        }

        int renderDistChunks = mc.options.getEffectiveRenderDistance() + 1;
        int camSecX = SectionPos.posToSectionCoord(camPos.x);
        int camSecZ = SectionPos.posToSectionCoord(camPos.z);
        int maxDistSq = renderDistChunks * renderDistChunks;
        int bakesThisFrame = 0;

        for (long sectionKey : sectionKeys) {
            int sX = SectionPos.x(sectionKey);
            int sY = SectionPos.y(sectionKey);
            int sZ = SectionPos.z(sectionKey);
            int dSecX = sX - camSecX;
            int dSecZ = sZ - camSecZ;
            if (dSecX * dSecX + dSecZ * dSecZ > maxDistSq) continue;

            int secX = sX << 4;
            int secY = sY << 4;
            int secZ = sZ << 4;
            if (frustum != null && !frustum.isVisible(new AABB(secX, secY, secZ, secX + 16, secY + 16, secZ + 16))) {
                continue;
            }

            List<BakedSectionLayer> bakedLayers = SECTION_BAKED_CACHE.get(sectionKey);
            if (bakedLayers == null) {
                if (bakesThisFrame >= 8 || !level.hasChunk(sX, sZ)) continue;
                List<BlockPos> positions = SECTION_SHADED_BLOCKS.get(sectionKey);
                if (positions == null || positions.isEmpty()) continue;
                bakedLayers = bakeSection(sectionKey, positions, level);
                SECTION_BAKED_CACHE.put(sectionKey, bakedLayers);
                bakesThisFrame++;
            }
            if (bakedLayers.isEmpty()) continue;

            float dx = (float) (secX - camPos.x);
            float dy = (float) (secY - camPos.y);
            float dz = (float) (secZ - camPos.z);

            for (int l = 0; l < bakedLayers.size(); l++) {
                BakedSectionLayer layer = bakedLayers.get(l);
                VertexConsumer buffer = layer.targetSource.getBuffer(layer.renderType);
                float[] xs = layer.xs, ys = layer.ys, zs = layer.zs, us = layer.us, vs = layer.vs;
                int[] colors = layer.colors;
                int count = layer.vertexCount;
                for (int i = 0; i < count; i++) {
                    buffer.addVertex(baseMatrix, xs[i] + dx, ys[i] + dy, zs[i] + dz)
                            .setColor(colors[i])
                            .setUv(us[i], vs[i]);
                }
            }
        }
    }

    /** Collects fluid or baked block quads for {@code state} at {@code pos} through {@code worldBlockEffect}'s filter. */
    public static void collectBlockQuads(
            BlockState state, BlockPos pos, BlockAndTintGetter level, PoseStack poseStack,
            VertexConsumer rawShaderConsumer, int packedLight, int packedOverlay, ShaderEffect worldBlockEffect
    ) {
        Minecraft mc = Minecraft.getInstance();
        ShaderVertexConsumer filteringConsumer = new ShaderVertexConsumer(
                null, () -> rawShaderConsumer, worldBlockEffect, null, InventoryMenu.BLOCK_ATLAS, null
        );

        FluidState fluidState = state.getFluidState();
        if (!fluidState.isEmpty()) {
            float ox = -(pos.getX() & 15), oy = -(pos.getY() & 15), oz = -(pos.getZ() & 15);
            PoseStack.Pose pose = poseStack.last();
            VertexConsumer fluidConsumer = new VertexConsumer() {
                @Override
                public VertexConsumer addVertex(float x, float y, float z) {
                    return filteringConsumer.addVertex(pose, x + ox, y + oy, z + oz);
                }

                @Override
                public VertexConsumer setColor(int r, int g, int b, int a) {
                    return filteringConsumer.setColor(r, g, b, a);
                }

                @Override
                public VertexConsumer setUv(float u, float v) {
                    return filteringConsumer.setUv(u, v);
                }

                @Override
                public VertexConsumer setUv1(int u, int v) {
                    return filteringConsumer.setUv1(u, v);
                }

                @Override
                public VertexConsumer setUv2(int u, int v) {
                    return filteringConsumer.setUv2(u, v);
                }

                @Override
                public VertexConsumer setNormal(float x, float y, float z) {
                    return filteringConsumer.setNormal(pose, x, y, z);
                }
            };
            mc.getBlockRenderer().renderLiquid(pos, level, fluidConsumer, state, fluidState);
            filteringConsumer.flushPending();
            return;
        }

        BakedModel model = mc.getBlockRenderer().getBlockModel(state);
        RandomSource random = RandomSource.create(state.getSeed(pos));
        ModelData modelData = level.getModelData(pos);
        PoseStack.Pose pose = poseStack.last();

        for (Direction dir : DIRECTIONS_AND_NULL) {
            if (dir != null && !Block.shouldRenderFace(state, level, pos, dir, pos.relative(dir))) continue;
            int faceLight = dir != null ? LevelRenderer.getLightColor(level, pos.relative(dir)) : packedLight;
            random.setSeed(state.getSeed(pos));
            List<BakedQuad> quads = model.getQuads(state, dir, random, modelData, null);
            for (BakedQuad quad : quads) {
                float r = 1.0F, g = 1.0F, b = 1.0F;
                if (quad.isTinted()) {
                    int color = mc.getBlockColors().getColor(state, level, pos, quad.getTintIndex());
                    r = FastColor.ARGB32.red(color) / 255.0F;
                    g = FastColor.ARGB32.green(color) / 255.0F;
                    b = FastColor.ARGB32.blue(color) / 255.0F;
                }
                filteringConsumer.putBulkData(pose, quad, r, g, b, 1.0F, faceLight, packedOverlay, true);
            }
        }
        filteringConsumer.flushPending();
    }
}
