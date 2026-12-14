package com.goo.goo_lib.client.render.lightning;

import com.goo.goo_lib.util.lightning.LightningConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Procedural geometry generator for jagged or Chaikin-smoothed lightning bolts,
 * tapered secondary branches, entity surface-crawl arcs, and mob/block-AABB-snapping sparks.
 *
 * <h3>Key {@link LightningConfig} Parameters Used</h3>
 * <ul>
 *   <li>{@code subdivisions} — recursive midpoint-displacement depth ({@code 1..6}; higher = finer detail)</li>
 *   <li>{@code jaggedness} — perpendicular displacement magnitude relative to segment length</li>
 *   <li>{@code smoothingIterations} — Chaikin corner-cutting passes ({@code 0} = sharp classic lightning, {@code 1..3} = curved plasma)</li>
 *   <li>{@code branchChance} — probability of spawning a secondary branch at each midpoint</li>
 *   <li>{@code maxBranchDepth} — maximum recursive branch depth</li>
 *   <li>{@code branchLengthScale} — length multiplier applied to child branches</li>
 *   <li>{@code branchThicknessScale} — thickness multiplier applied to child branches</li>
 *   <li>{@code arcLength} — fallback arc span in open air or on entity AABBs</li>
 *   <li>{@code burstRadius} — search radius in blocks for snapping arcs to nearby mobs &amp; solid block AABBs</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class LightningBoltGenerator {

    /**
     * Single polyline chain representing a trunk or branch of a lightning bolt.
     */
    public record SegmentChain(List<Vec3> points, float thicknessScale, float alphaScale, boolean isBranch) {}

    /**
     * Snapped endpoint on either a world-space solid block AABB ({@code targetEntityId == -1})
     * or a living entity's AABB ({@code targetEntityId >= 0}, with {@code point} relative to entity position).
     */
    public record SnapTarget(Vec3 point, int targetEntityId) {}

    private LightningBoltGenerator() {}

    /**
     * Generates a complete bolt mesh (main trunk + optional recursive branches) between {@code start} and {@code end}.
     *
     * @param start  world-space start position
     * @param end    world-space end position
     * @param config geometry/branching configuration ({@code subdivisions}, {@code jaggedness}, {@code smoothingIterations}, {@code branchChance}, etc.)
     * @param seed   deterministic RNG seed for bolt shape
     * @return list of {@link SegmentChain}s (main trunk first, followed by any recursive branches)
     */
    public static List<SegmentChain> generateBolt(Vec3 start, Vec3 end, LightningConfig config, long seed) {
        List<SegmentChain> chains = new ArrayList<>();
        Random rand = new Random(seed);
        int subdivisions = Mth.clamp(config.getSubdivisions(), 1, 6);

        generateChainRecursive(
                chains, start, end, config, rand,
                subdivisions, 0, 1.0F, 1.0F, false
        );
        return chains;
    }

    private static void generateChainRecursive(
            List<SegmentChain> out,
            Vec3 start,
            Vec3 end,
            LightningConfig config,
            Random rand,
            int subdivisions,
            int branchDepth,
            float thicknessScale,
            float alphaScale,
            boolean isBranch
    ) {
        List<Vec3> points = new ArrayList<>((1 << subdivisions) + 1);
        points.add(start);
        points.add(end);

        Vec3 delta = end.subtract(start);
        double totalLen = delta.length();
        if (totalLen < 1.0E-4) {
            return;
        }
        Vec3 dir = delta.scale(1.0 / totalLen);
        Vec3 upRef = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 perp1 = dir.cross(upRef).normalize();
        Vec3 perp2 = dir.cross(perp1).normalize();

        double displacement = totalLen * config.getJaggedness();
        for (int step = 0; step < subdivisions; step++) {
            List<Vec3> next = new ArrayList<>(points.size() * 2);
            for (int i = 0; i < points.size() - 1; i++) {
                Vec3 a = points.get(i);
                Vec3 b = points.get(i + 1);
                Vec3 mid = a.add(b).scale(0.5);

                double angle = rand.nextDouble() * Math.PI * 2.0;
                double mag = (rand.nextDouble() * 0.65 + 0.35) * displacement * (rand.nextBoolean() ? 1.0 : -1.0);
                Vec3 offset = perp1.scale(Math.cos(angle) * mag).add(perp2.scale(Math.sin(angle) * mag));
                Vec3 displacedMid = mid.add(offset);

                next.add(a);
                next.add(displacedMid);

                if (branchDepth < config.getMaxBranchDepth()
                        && step >= 1 && step <= subdivisions - 2
                        && rand.nextFloat() < config.getBranchChance()) {
                    double branchLen = totalLen * config.getBranchLengthScale() * Math.pow(0.6, step);
                    Vec3 branchDir = dir.add(perp1.scale((rand.nextDouble() - 0.5) * 1.6))
                            .add(perp2.scale((rand.nextDouble() - 0.5) * 1.6))
                            .normalize();
                    Vec3 branchEnd = displacedMid.add(branchDir.scale(branchLen));
                    generateChainRecursive(
                            out, displacedMid, branchEnd, config, rand,
                            Math.max(1, subdivisions - 1), branchDepth + 1,
                            thicknessScale * config.getBranchThicknessScale(),
                            alphaScale * 0.78F,
                            true
                    );
                }
            }
            next.add(points.getLast());
            points = next;
            displacement *= 0.52;
        }

        int smoothIters = Mth.clamp(config.getSmoothingIterations(), 0, 3);
        for (int s = 0; s < smoothIters; s++) {
            points = applyChaikin(points);
        }

        out.addFirst(new SegmentChain(points, thicknessScale, alphaScale, isBranch));
    }

    private static List<Vec3> applyChaikin(List<Vec3> input) {
        if (input.size() < 3) return input;
        List<Vec3> out = new ArrayList<>(input.size() * 2);
        out.add(input.getFirst());
        for (int i = 0; i < input.size() - 1; i++) {
            Vec3 p0 = input.get(i);
            Vec3 p1 = input.get(i + 1);
            out.add(p0.lerp(p1, 0.25));
            out.add(p0.lerp(p1, 0.75));
        }
        out.add(input.getLast());
        return out;
    }

    /**
     * Picks two points on the surface of {@code box} separated by approximately {@code arcLength}
     * so static arcs hug the entity's bounding box cleanly.
     *
     * @param box       entity-local bounding box
     * @param rand      random source
     * @param arcLength target arc span in blocks (from {@link LightningConfig#getArcLength()})
     * @return two-element array {@code [start, end]} relative to the entity's position
     */
    public static Vec3[] generateSurfaceArc(AABB box, Random rand, float arcLength) {
        Vec3 start = randomPointOnBox(box, rand);
        Vec3 offset = new Vec3(
                (rand.nextDouble() - 0.5) * 2.0,
                (rand.nextDouble() - 0.5) * 2.0,
                (rand.nextDouble() - 0.5) * 2.0
        ).normalize().scale(arcLength);
        Vec3 rawEnd = start.add(offset);
        Vec3 clampedEnd = new Vec3(
                Mth.clamp(rawEnd.x, box.minX - 0.05, box.maxX + 0.05),
                Mth.clamp(rawEnd.y, box.minY - 0.05, box.maxY + 0.05),
                Mth.clamp(rawEnd.z, box.minZ - 0.05, box.maxZ + 0.05)
        );
        return new Vec3[]{start, clampedEnd};
    }

    /**
     * Finds a snap target around {@code origin} within {@code maxRadius} using a 50/50 random mix
     * between nearby living mobs and nearby solid block collision AABBs when both are in range.
     *
     * @param level     active client level
     * @param origin    world-space search origin
     * @param maxRadius maximum search distance in blocks (from {@link LightningConfig#getBurstRadius()})
     * @param exclude   optional entity to exclude from mob snapping (e.g. the burst source entity)
     * @param rand      random source
     * @return a snapped {@link SnapTarget}, or {@code null} if neither mobs nor solid blocks are nearby
     */
    @Nullable
    public static SnapTarget findNearbySnapTarget(
            ClientLevel level, Vec3 origin, float maxRadius, @Nullable Entity exclude, Random rand
    ) {
        boolean tryMobFirst = rand.nextBoolean();
        if (tryMobFirst) {
            SnapTarget mob = findNearbyMobSurface(level, origin, maxRadius, exclude, rand);
            if (mob != null) return mob;
            Vec3 block = findNearbyBlockSurface(level, origin, maxRadius, rand);
            return block != null ? new SnapTarget(block, -1) : null;
        } else {
            Vec3 block = findNearbyBlockSurface(level, origin, maxRadius, rand);
            if (block != null) return new SnapTarget(block, -1);
            return findNearbyMobSurface(level, origin, maxRadius, exclude, rand);
        }
    }

    /**
     * Searches nearby living entities around {@code origin} within {@code maxRadius} and returns
     * a local-offset {@link SnapTarget} on a random face of the chosen mob's bounding box.
     */
    @Nullable
    public static SnapTarget findNearbyMobSurface(
            ClientLevel level, Vec3 origin, float maxRadius, @Nullable Entity exclude, Random rand
    ) {
        AABB searchBox = AABB.ofSize(origin, maxRadius * 2.0, maxRadius * 2.0, maxRadius * 2.0);
        List<Entity> candidates = level.getEntities(
                exclude, searchBox,
                e -> e instanceof LivingEntity && e.isAlive() && e.position().distanceToSqr(origin) <= maxRadius * maxRadius
        );
        if (candidates.isEmpty()) {
            return null;
        }
        Entity chosen = candidates.get(rand.nextInt(candidates.size()));
        AABB localBox = chosen.getBoundingBox().move(-chosen.getX(), -chosen.getY(), -chosen.getZ());
        Vec3 localPoint = randomPointOnBox(localBox, rand);
        return new SnapTarget(localPoint, chosen.getId());
    }

    /**
     * Searches nearby blocks around {@code origin} within {@code maxRadius} for a non-empty
     * collision shape and snaps an endpoint onto one of its AABB faces.
     *
     * @param level     active client level
     * @param origin    world-space search origin
     * @param maxRadius maximum search distance in blocks
     * @param rand      random source
     * @return a snapped world-space surface point, or {@code null} if no solid block is nearby
     */
    @Nullable
    public static Vec3 findNearbyBlockSurface(ClientLevel level, Vec3 origin, float maxRadius, Random rand) {
        int rad = Math.max(1, Mth.ceil(maxRadius));
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        int ox = Mth.floor(origin.x);
        int oy = Mth.floor(origin.y);
        int oz = Mth.floor(origin.z);

        for (int attempt = 0; attempt < 16; attempt++) {
            int dx = rand.nextInt(rad * 2 + 1) - rad;
            int dy = rand.nextInt(rad * 2 + 1) - rad;
            int dz = rand.nextInt(rad * 2 + 1) - rad;
            if (dx == 0 && dy == 0 && dz == 0) continue;

            mutable.set(ox + dx, oy + dy, oz + dz);
            BlockState state = level.getBlockState(mutable);
            if (state.isAir()) continue;

            VoxelShape shape = state.getCollisionShape(level, mutable);
            if (shape.isEmpty()) continue;

            List<AABB> aabbs = shape.toAabbs();
            if (aabbs.isEmpty()) continue;

            AABB localBox = aabbs.get(rand.nextInt(aabbs.size()));
            AABB worldBox = localBox.move(mutable.getX(), mutable.getY(), mutable.getZ());
            Vec3 candidate = randomPointOnBox(worldBox, rand);
            if (candidate.distanceToSqr(origin) <= maxRadius * maxRadius) {
                return candidate;
            }
        }
        return null;
    }

    private static Vec3 randomPointOnBox(AABB box, Random rand) {
        int face = rand.nextInt(6);
        double u = rand.nextDouble();
        double v = rand.nextDouble();
        return switch (face) {
            case 0 -> new Vec3(Mth.lerp(u, box.minX, box.maxX), box.minY, Mth.lerp(v, box.minZ, box.maxZ));
            case 1 -> new Vec3(Mth.lerp(u, box.minX, box.maxX), box.maxY, Mth.lerp(v, box.minZ, box.maxZ));
            case 2 -> new Vec3(Mth.lerp(u, box.minX, box.maxX), Mth.lerp(v, box.minY, box.maxY), box.minZ);
            case 3 -> new Vec3(Mth.lerp(u, box.minX, box.maxX), Mth.lerp(v, box.minY, box.maxY), box.maxZ);
            case 4 -> new Vec3(box.minX, Mth.lerp(u, box.minY, box.maxY), Mth.lerp(v, box.minZ, box.maxZ));
            default -> new Vec3(box.maxX, Mth.lerp(u, box.minY, box.maxY), Mth.lerp(v, box.minZ, box.maxZ));
        };
    }
}
