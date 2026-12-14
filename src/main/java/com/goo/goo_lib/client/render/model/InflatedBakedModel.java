package com.goo.goo_lib.client.render.model;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@OnlyIn(Dist.CLIENT)
public class InflatedBakedModel extends BakedModelWrapper<BakedModel> {
    private static final float INF_DIST = 1.0E12F;

    private final float texelSize;
    private final Map<ItemDisplayContext, Float> contextScales;
    private final float defaultTexelSize;

    // the model transform cache map
    private final Map<ItemDisplayContext, BakedModel> transformCache;

    @Nullable
    private List<BakedQuad> cachedHullQuads;

    public InflatedBakedModel(BakedModel originalModel, ContextScale... scales) {
        super(originalModel);
        this.contextScales = new EnumMap<>(ItemDisplayContext.class);
        this.transformCache = new EnumMap<>(ItemDisplayContext.class); // init cache on root parent

        if (scales != null && scales.length != 0) {
            this.defaultTexelSize = scales[0].texelSize();
            this.texelSize = this.defaultTexelSize;

            for (ContextScale config : scales) {
                this.contextScales.put(config.context(), config.texelSize());
            }
        } else {
            this.defaultTexelSize = 1 / 16F;
            this.texelSize = this.defaultTexelSize;
        }
    }

    private InflatedBakedModel(
            BakedModel originalModel,
            Map<ItemDisplayContext, Float> contextScales,
            float defaultTexelSize,
            float activeTexelSize,
            Map<ItemDisplayContext, BakedModel> transformCache
    ) {
        super(originalModel);
        this.contextScales = contextScales;
        this.defaultTexelSize = defaultTexelSize;
        this.texelSize = activeTexelSize;
        this.transformCache = transformCache; // pass through reference to shared cache
    }

    @Override
    public @NotNull BakedModel applyTransform(@NotNull ItemDisplayContext cameraTransformType, @NotNull PoseStack poseStack, boolean applyLeftHandTransform) {
        if (this.transformCache.containsKey(cameraTransformType)) {
            BakedModel cachedModel = this.transformCache.get(cameraTransformType);
            cachedModel.getTransforms().getTransform(cameraTransformType).apply(applyLeftHandTransform, poseStack);
            return cachedModel;
        }

        // 1. apply transforms to the posestack first
        BakedModel transformed = this.originalModel.applyTransform(cameraTransformType, poseStack, applyLeftHandTransform);

        // 2. determine the true scale applied by the model context
        Vector3f scale = new Vector3f(1.0F, 1.0F, 1.0F);
        ItemTransforms transforms = this.originalModel.getTransforms();
        if (transforms != ItemTransforms.NO_TRANSFORMS) {
            scale.set(transforms.getTransform(cameraTransformType).scale);
        }

        // 3. if root scale was flat, check the returned transformed perspective sub-model
        if (scale.x() == 1.0F && scale.y() == 1.0F) {
            ItemTransforms subTransforms = transformed.getTransforms();
            if (subTransforms != ItemTransforms.NO_TRANSFORMS) {
                ItemTransform subTransform = subTransforms.getTransform(cameraTransformType);
                if (subTransform == ItemTransform.NO_TRANSFORM) {
                    subTransform = subTransforms.getTransform(ItemDisplayContext.FIXED);
                }
                if (subTransform != ItemTransform.NO_TRANSFORM) {
                    scale.set(subTransform.scale);
                }
            }
        }

        // 4. normalize thickness or fallback to base if scale matches screen space execution
        float perspectiveBaseTexel = this.contextScales.getOrDefault(cameraTransformType, this.defaultTexelSize);

        // if the model architecture returns itself, it means scale is applied via matrix stack only
        boolean isVanillaStyle = transformed == this.originalModel;
        float finalTexelSize = (scale.x() != 0.0F && !isVanillaStyle) ? perspectiveBaseTexel / Math.abs(scale.x()) : perspectiveBaseTexel;

        BakedModel finalModel = new InflatedBakedModel(transformed, this.contextScales, this.defaultTexelSize, finalTexelSize, this.transformCache);
        this.transformCache.put(cameraTransformType, finalModel);
        return finalModel;
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand) {
        if (side != null) {
            return List.of();
        }
        if (this.cachedHullQuads == null) {
            this.cachedHullQuads = buildVoxelHullQuads(state, rand);
        }
        return this.cachedHullQuads;
    }

    private List<BakedQuad> buildVoxelHullQuads(BlockState state, RandomSource rand) {
        if (this.texelSize <= 0.0F) {
            return List.of();
        }

        List<BakedQuad> originalQuads = new ArrayList<>(this.originalModel.getQuads(state, null, rand));
        for (Direction dir : Direction.values()) {
            originalQuads.addAll(this.originalModel.getQuads(state, dir, rand));
        }
        if (originalQuads.isEmpty()) {
            return List.of();
        }

        // 1. Compute AABB over all vertices
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        for (BakedQuad quad : originalQuads) {
            int[] v = quad.getVertices();
            for (int i = 0; i < 4; i++) {
                int base = i * 8;
                float x = Float.intBitsToFloat(v[base]);
                float y = Float.intBitsToFloat(v[base + 1]);
                float z = Float.intBitsToFloat(v[base + 2]);
                if (x < minX) minX = x;
                if (y < minY) minY = y;
                if (z < minZ) minZ = z;
                if (x > maxX) maxX = x;
                if (y > maxY) maxY = y;
                if (z > maxZ) maxZ = z;
            }
        }

        // 2. Choose adaptive voxel cell size by volume budget (target 1/64 = 4 sub-voxels per texel)
        float cellSize = 1.0F / 64.0F;
        float pad = this.texelSize + cellSize * 2.0F;
        float extX = (maxX - minX) + 2.0F * pad;
        float extY = (maxY - minY) + 2.0F * pad;
        float extZ = (maxZ - minZ) + 2.0F * pad;

        while ((extX / cellSize) * (extY / cellSize) * (extZ / cellSize) > 262_144.0F
                || extX / cellSize > 128.0F
                || extY / cellSize > 128.0F
                || extZ / cellSize > 128.0F) {
            cellSize *= 1.25F;
            pad = this.texelSize + cellSize * 2.0F;
            extX = (maxX - minX) + 2.0F * pad;
            extY = (maxY - minY) + 2.0F * pad;
            extZ = (maxZ - minZ) + 2.0F * pad;
        }

        // Snap origin to exact multiples of cellSize so voxel faces align symmetrically
        float ox = (float) Math.floor((minX - pad) / cellSize) * cellSize;
        float oy = (float) Math.floor((minY - pad) / cellSize) * cellSize;
        float oz = (float) Math.floor((minZ - pad) / cellSize) * cellSize;

        int nx = Math.max(4, Mth.ceil((maxX + pad - ox) / cellSize));
        int ny = Math.max(4, Mth.ceil((maxY + pad - oy) / cellSize));
        int nz = Math.max(4, Mth.ceil((maxZ + pad - oz) / cellSize));
        int totalCells = nx * ny * nz;

        // 3. Rasterize original quads (with sprite alpha test) into voxel grid
        boolean[] solid = new boolean[totalCells];
        TextureAtlasSprite hullSprite = null;
        float opaqueU = 0.0F;
        float opaqueV = 0.0F;
        boolean foundOpaqueUv = false;

        Vector3f[] pos = new Vector3f[4];
        float[] uArr = new float[4];
        float[] vArr = new float[4];

        for (BakedQuad quad : originalQuads) {
            int[] verts = quad.getVertices();
            for (int i = 0; i < 4; i++) {
                int base = i * 8;
                pos[i] = new Vector3f(
                        Float.intBitsToFloat(verts[base]),
                        Float.intBitsToFloat(verts[base + 1]),
                        Float.intBitsToFloat(verts[base + 2])
                );
                uArr[i] = Float.intBitsToFloat(verts[base + 4]);
                vArr[i] = Float.intBitsToFloat(verts[base + 5]);
            }

            TextureAtlasSprite sprite = quad.getSprite();
            for (int tri = 0; tri < 2; tri++) {
                int i0 = 0;
                int i1 = tri == 0 ? 1 : 2;
                int i2 = tri == 0 ? 2 : 3;

                float d01 = pos[i0].distance(pos[i1]);
                float d12 = pos[i1].distance(pos[i2]);
                float d20 = pos[i2].distance(pos[i0]);
                float maxEdge = Math.max(d01, Math.max(d12, d20));
                int steps = Math.min(192, Math.max(1, Mth.ceil(maxEdge / (cellSize * 0.5F))));

                for (int si = 0; si < steps; si++) {
                    for (int sj = 0; sj < steps - si; sj++) {
                        // Lower-left sub-triangle centroid (strictly interior: w0, w1, w2 > 0)
                        float w1 = (si + (1.0F / 3.0F)) / steps;
                        float w2 = (sj + (1.0F / 3.0F)) / steps;
                        float w0 = 1.0F - w1 - w2;
                        if (sampleTrianglePoint(
                                pos, uArr, vArr, i0, i1, i2, w0, w1, w2,
                                sprite, ox, oy, oz, cellSize, nx, ny, nz, solid
                        )) {
                            if (!foundOpaqueUv && sprite != null) {
                                hullSprite = sprite;
                                opaqueU = w0 * uArr[i0] + w1 * uArr[i1] + w2 * uArr[i2];
                                opaqueV = w0 * vArr[i0] + w1 * vArr[i1] + w2 * vArr[i2];
                                foundOpaqueUv = true;
                            }
                        }

                        // Upper-right sub-triangle centroid (strictly interior)
                        if (si + sj + 1 < steps) {
                            w1 = (si + (2.0F / 3.0F)) / steps;
                            w2 = (sj + (2.0F / 3.0F)) / steps;
                            w0 = 1.0F - w1 - w2;
                            if (sampleTrianglePoint(
                                    pos, uArr, vArr, i0, i1, i2, w0, w1, w2,
                                    sprite, ox, oy, oz, cellSize, nx, ny, nz, solid
                            )) {
                                if (!foundOpaqueUv && sprite != null) {
                                    hullSprite = sprite;
                                    opaqueU = w0 * uArr[i0] + w1 * uArr[i1] + w2 * uArr[i2];
                                    opaqueV = w0 * vArr[i0] + w1 * vArr[i1] + w2 * vArr[i2];
                                    foundOpaqueUv = true;
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!foundOpaqueUv) {
            BakedQuad first = originalQuads.get(0);
            hullSprite = first.getSprite();
            if (hullSprite != null) {
                opaqueU = (hullSprite.getU0() + hullSprite.getU1()) * 0.5F;
                opaqueV = (hullSprite.getV0() + hullSprite.getV1()) * 0.5F;
            }
        }

        // 4. Exact 3D Squared Euclidean Distance Transform (separable 1D passes)
        float[] distSq = new float[totalCells];
        for (int i = 0; i < totalCells; i++) {
            distSq[i] = solid[i] ? 0.0F : INF_DIST;
        }

        int maxDim = Math.max(nx, Math.max(ny, nz));
        float[] fBuf = new float[maxDim];
        float[] dOut = new float[maxDim];
        int[] vBuf = new int[maxDim];
        float[] zBuf = new float[maxDim + 1];

        // Pass along X
        for (int z = 0; z < nz; z++) {
            for (int y = 0; y < ny; y++) {
                int rowBase = nx * (y + ny * z);
                for (int x = 0; x < nx; x++) {
                    fBuf[x] = distSq[rowBase + x];
                }
                edt1D(fBuf, dOut, vBuf, zBuf, nx);
                for (int x = 0; x < nx; x++) {
                    distSq[rowBase + x] = dOut[x];
                }
            }
        }

        // Pass along Y
        for (int z = 0; z < nz; z++) {
            for (int x = 0; x < nx; x++) {
                int colBase = x + nx * ny * z;
                for (int y = 0; y < ny; y++) {
                    fBuf[y] = distSq[colBase + nx * y];
                }
                edt1D(fBuf, dOut, vBuf, zBuf, ny);
                for (int y = 0; y < ny; y++) {
                    distSq[colBase + nx * y] = dOut[y];
                }
            }
        }

        // Pass along Z
        for (int y = 0; y < ny; y++) {
            for (int x = 0; x < nx; x++) {
                int zBase = x + nx * y;
                int stride = nx * ny;
                for (int z = 0; z < nz; z++) {
                    fBuf[z] = distSq[zBase + stride * z];
                }
                edt1D(fBuf, dOut, vBuf, zBuf, nz);
                for (int z = 0; z < nz; z++) {
                    distSq[zBase + stride * z] = dOut[z];
                }
            }
        }

        float rVoxels = this.texelSize / cellSize;
        float rSq = rVoxels * rVoxels;
        boolean[] dilated = new boolean[totalCells];
        for (int i = 0; i < totalCells; i++) {
            dilated[i] = distSq[i] <= rSq;
        }

        // 5. Exterior BFS flood-fill from (0, 0, 0) to eliminate interior cavities
        boolean[] exterior = new boolean[totalCells];
        int[] queue = new int[totalCells];
        int head = 0;
        int tail = 0;
        if (!dilated[0]) {
            exterior[0] = true;
            queue[tail++] = 0;
        }
        int strideZ = nx * ny;
        while (head < tail) {
            int cur = queue[head++];
            int cz = cur / strideZ;
            int rem = cur - cz * strideZ;
            int cy = rem / nx;
            int cx = rem - cy * nx;

            if (cx > 0) {
                int nIdx = cur - 1;
                if (!dilated[nIdx] && !exterior[nIdx]) { exterior[nIdx] = true; queue[tail++] = nIdx; }
            }
            if (cx + 1 < nx) {
                int nIdx = cur + 1;
                if (!dilated[nIdx] && !exterior[nIdx]) { exterior[nIdx] = true; queue[tail++] = nIdx; }
            }
            if (cy > 0) {
                int nIdx = cur - nx;
                if (!dilated[nIdx] && !exterior[nIdx]) { exterior[nIdx] = true; queue[tail++] = nIdx; }
            }
            if (cy + 1 < ny) {
                int nIdx = cur + nx;
                if (!dilated[nIdx] && !exterior[nIdx]) { exterior[nIdx] = true; queue[tail++] = nIdx; }
            }
            if (cz > 0) {
                int nIdx = cur - strideZ;
                if (!dilated[nIdx] && !exterior[nIdx]) { exterior[nIdx] = true; queue[tail++] = nIdx; }
            }
            if (cz + 1 < nz) {
                int nIdx = cur + strideZ;
                if (!dilated[nIdx] && !exterior[nIdx]) { exterior[nIdx] = true; queue[tail++] = nIdx; }
            }
        }

        // 6. 3D Greedy Meshing of outer boundary faces with strictly inverted winding
        int[] dims = {nx, ny, nz};
        float[] origins = {ox, oy, oz};
        List<BakedQuad> hullQuads = new ArrayList<>();

        for (Direction dir : Direction.values()) {
            int dAxis = dir.getAxis().ordinal(); // 0=X, 1=Y, 2=Z
            int uAxis = (dAxis + 1) % 3;
            int vAxis = (dAxis + 2) % 3;
            int step = dir.getAxisDirection().getStep(); // +1 or -1

            int nD = dims[dAxis];
            int nU = dims[uAxis];
            int nV = dims[vAxis];
            boolean[] mask = new boolean[nU * nV];

            for (int s = 0; s < nD; s++) {
                int neighborS = s + step;
                boolean neighborInBounds = neighborS >= 0 && neighborS < nD;
                boolean anyFace = false;

                for (int v = 0; v < nV; v++) {
                    for (int u = 0; u < nU; u++) {
                        int idx = gridIndex(dAxis, uAxis, vAxis, s, u, v, nx, strideZ);
                        boolean isSolid = !exterior[idx];
                        boolean neighborEmpty = !neighborInBounds
                                || exterior[gridIndex(dAxis, uAxis, vAxis, neighborS, u, v, nx, strideZ)];
                        boolean emit = isSolid && neighborEmpty;
                        mask[u + v * nU] = emit;
                        if (emit) anyFace = true;
                    }
                }
                if (!anyFace) continue;

                float planeCoord = origins[dAxis] + (s + (step > 0 ? 1 : 0)) * cellSize;

                for (int v0 = 0; v0 < nV; v0++) {
                    for (int u0 = 0; u0 < nU; u0++) {
                        if (!mask[u0 + v0 * nU]) continue;

                        int w = 1;
                        while (u0 + w < nU && mask[(u0 + w) + v0 * nU]) {
                            w++;
                        }

                        int h = 1;
                        outerHeight:
                        while (v0 + h < nV) {
                            for (int k = 0; k < w; k++) {
                                if (!mask[(u0 + k) + (v0 + h) * nU]) {
                                    break outerHeight;
                                }
                            }
                            h++;
                        }

                        for (int dv = 0; dv < h; dv++) {
                            for (int du = 0; du < w; du++) {
                                mask[(u0 + du) + (v0 + dv) * nU] = false;
                            }
                        }

                        float uMin = origins[uAxis] + u0 * cellSize;
                        float uMax = origins[uAxis] + (u0 + w) * cellSize;
                        float vMin = origins[vAxis] + v0 * cellSize;
                        float vMax = origins[vAxis] + (v0 + h) * cellSize;

                        hullQuads.add(buildInvertedGreedyQuad(
                                dAxis, uAxis, vAxis, planeCoord,
                                uMin, uMax, vMin, vMax,
                                dir, hullSprite, opaqueU, opaqueV
                        ));
                    }
                }
            }
        }

        return hullQuads;
    }

    private static boolean sampleTrianglePoint(
            Vector3f[] pos, float[] uArr, float[] vArr,
            int i0, int i1, int i2, float w0, float w1, float w2,
            @Nullable TextureAtlasSprite sprite,
            float ox, float oy, float oz, float cellSize,
            int nx, int ny, int nz, boolean[] solid
    ) {
        if (sprite != null) {
            float su = w0 * uArr[i0] + w1 * uArr[i1] + w2 * uArr[i2];
            float sv = w0 * vArr[i0] + w1 * vArr[i1] + w2 * vArr[i2];
            SpriteContents contents = sprite.contents();
            float du = sprite.getU1() - sprite.getU0();
            float dv = sprite.getV1() - sprite.getV0();
            int sw = contents.width();
            int sh = contents.height();
            int px = Math.abs(du) > 1.0E-7F
                    ? Mth.clamp((int) (((su - sprite.getU0()) / du) * sw), 0, sw - 1)
                    : 0;
            int py = Math.abs(dv) > 1.0E-7F
                    ? Mth.clamp((int) (((sv - sprite.getV0()) / dv) * sh), 0, sh - 1)
                    : 0;
            if (contents.isTransparent(0, px, py)) {
                return false;
            }
        }

        float sx = w0 * pos[i0].x() + w1 * pos[i1].x() + w2 * pos[i2].x();
        float sy = w0 * pos[i0].y() + w1 * pos[i1].y() + w2 * pos[i2].y();
        float sz = w0 * pos[i0].z() + w1 * pos[i1].z() + w2 * pos[i2].z();

        int gx = Mth.clamp((int) Math.floor((sx - ox) / cellSize), 1, nx - 2);
        int gy = Mth.clamp((int) Math.floor((sy - oy) / cellSize), 1, ny - 2);
        int gz = Mth.clamp((int) Math.floor((sz - oz) / cellSize), 1, nz - 2);
        solid[gx + nx * (gy + ny * gz)] = true;
        return true;
    }

    private static int gridIndex(int dAxis, int uAxis, int vAxis, int d, int u, int v, int nx, int strideZ) {
        int x = 0, y = 0, z = 0;
        if (dAxis == 0) x = d; else if (dAxis == 1) y = d; else z = d;
        if (uAxis == 0) x = u; else if (uAxis == 1) y = u; else z = u;
        if (vAxis == 0) x = v; else if (vAxis == 1) y = v; else z = v;
        return x + y * nx + z * strideZ;
    }

    private static BakedQuad buildInvertedGreedyQuad(
            int dAxis, int uAxis, int vAxis,
            float dCoord, float uMin, float uMax, float vMin, float vMax,
            Direction outwardDir, TextureAtlasSprite sprite, float uTex, float vTex
    ) {
        Vector3f[] corners = new Vector3f[4];
        corners[0] = makeAxisVec(dAxis, uAxis, vAxis, dCoord, uMin, vMin);
        corners[1] = makeAxisVec(dAxis, uAxis, vAxis, dCoord, uMax, vMin);
        corners[2] = makeAxisVec(dAxis, uAxis, vAxis, dCoord, uMax, vMax);
        corners[3] = makeAxisVec(dAxis, uAxis, vAxis, dCoord, uMin, vMax);

        // Enforce strictly inverted winding: (c1 - c0) x (c2 - c0) must point OPPOSITE outwardDir
        Vector3f e1 = new Vector3f(corners[1]).sub(corners[0]);
        Vector3f e2 = new Vector3f(corners[2]).sub(corners[0]);
        Vector3f cross = e1.cross(e2);
        float dot = cross.dot(outwardDir.getStepX(), outwardDir.getStepY(), outwardDir.getStepZ());
        if (dot > 0.0F) {
            Vector3f tmp = corners[0];
            corners[0] = corners[3];
            corners[3] = tmp;
            tmp = corners[1];
            corners[1] = corners[2];
            corners[2] = tmp;
        }

        Direction inwardDir = outwardDir.getOpposite();
        int packedNormal = packNormal(inwardDir.getStepX(), inwardDir.getStepY(), inwardDir.getStepZ());
        int[] data = new int[32];
        int uBits = Float.floatToRawIntBits(uTex);
        int vBits = Float.floatToRawIntBits(vTex);

        for (int i = 0; i < 4; i++) {
            int base = i * 8;
            data[base] = Float.floatToRawIntBits(corners[i].x());
            data[base + 1] = Float.floatToRawIntBits(corners[i].y());
            data[base + 2] = Float.floatToRawIntBits(corners[i].z());
            data[base + 3] = 0xFFFFFFFF;
            data[base + 4] = uBits;
            data[base + 5] = vBits;
            data[base + 6] = 0;
            data[base + 7] = packedNormal;
        }

        return new BakedQuad(data, -1, inwardDir, sprite, false);
    }

    private static Vector3f makeAxisVec(int dAxis, int uAxis, int vAxis, float d, float u, float v) {
        float x = 0.0F, y = 0.0F, z = 0.0F;
        if (dAxis == 0) x = d; else if (dAxis == 1) y = d; else z = d;
        if (uAxis == 0) x = u; else if (uAxis == 1) y = u; else z = u;
        if (vAxis == 0) x = v; else if (vAxis == 1) y = v; else z = v;
        return new Vector3f(x, y, z);
    }

    private static int packNormal(float nx, float ny, float nz) {
        int bx = ((byte) Mth.clamp((int) (nx * 127.0F), -128, 127)) & 0xFF;
        int by = ((byte) Mth.clamp((int) (ny * 127.0F), -128, 127)) & 0xFF;
        int bz = ((byte) Mth.clamp((int) (nz * 127.0F), -128, 127)) & 0xFF;
        return bx | (by << 8) | (bz << 16);
    }

    /**
     * Exact 1D squared Euclidean distance transform (Felzenszwalb &amp; Huttenlocher).
     */
    private static void edt1D(float[] f, float[] d, int[] v, float[] z, int n) {
        int k = 0;
        v[0] = 0;
        z[0] = Float.NEGATIVE_INFINITY;
        z[1] = Float.POSITIVE_INFINITY;

        for (int q = 1; q < n; q++) {
            float s;
            while (true) {
                int r = v[k];
                float fq = f[q];
                float fr = f[r];
                s = ((fq + q * (float) q) - (fr + r * (float) r)) / (2.0F * (q - r));
                if (s > z[k]) {
                    break;
                }
                k--;
            }
            k++;
            v[k] = q;
            z[k] = s;
            z[k + 1] = Float.POSITIVE_INFINITY;
        }

        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) {
                k++;
            }
            float dx = q - v[k];
            d[q] = dx * dx + f[v[k]];
        }
    }

    public record ContextScale(ItemDisplayContext context, float texelSize) {
    }
}
