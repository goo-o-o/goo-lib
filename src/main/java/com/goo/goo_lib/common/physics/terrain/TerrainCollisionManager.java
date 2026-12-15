package com.goo.goo_lib.common.physics.terrain;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.physics.PhysicsCommand;
import com.goo.goo_lib.common.physics.PhysicsThread;
import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extracts exact {@link VoxelShape} block colliders per active 16x16x16 chunk section on the
 * server thread (with 3D greedy merging for full cubes) and sends them to {@link PhysicsThread}.
 */
public final class TerrainCollisionManager {
    private static final int EVICTION_GRACE_TICKS = 100;
    private static final int MAX_SECTIONS_BUILT_PER_TICK = 8;

    private final PhysicsThread physicsThread;
    private final Set<SectionPos> loadedSections = new HashSet<>();
    private final Map<SectionPos, Integer> evictionTimers = new HashMap<>();
    private final Set<SectionPos> dirtySections = ConcurrentHashMap.newKeySet();

    public TerrainCollisionManager(PhysicsThread physicsThread) {
        this.physicsThread = physicsThread;
    }

    public void markBlockDirty(BlockPos pos) {
        SectionPos sec = SectionPos.of(pos);
        dirtySections.add(sec);
        int lx = pos.getX() & 15;
        int ly = pos.getY() & 15;
        int lz = pos.getZ() & 15;
        if (lx == 0) dirtySections.add(SectionPos.of(sec.x() - 1, sec.y(), sec.z()));
        else if (lx == 15) dirtySections.add(SectionPos.of(sec.x() + 1, sec.y(), sec.z()));
        if (ly == 0) dirtySections.add(SectionPos.of(sec.x(), sec.y() - 1, sec.z()));
        else if (ly == 15) dirtySections.add(SectionPos.of(sec.x(), sec.y() + 1, sec.z()));
        if (lz == 0) dirtySections.add(SectionPos.of(sec.x(), sec.y(), sec.z() - 1));
        else if (lz == 15) dirtySections.add(SectionPos.of(sec.x(), sec.y(), sec.z() + 1));

        physicsThread.enqueue(new PhysicsCommand.WakeBodiesInBox(new AABB(pos).inflate(1.5)));
    }

    /**
     * Synchronously builds and enqueues the section containing {@code pos} and the section
     * directly below it so a newly spawned dynamic body has floor collision before {@code AddBody}.
     */
    public void ensureSectionsImmediate(ServerLevel level, Vec3 pos) {
        SectionPos center = SectionPos.of(BlockPos.containing(pos));
        for (int dy = 0; dy >= -1; dy--) {
            int sy = center.y() + dy;
            if (sy >= level.getMinSection() && sy < level.getMaxSection()) {
                SectionPos sec = SectionPos.of(center.x(), sy, center.z());
                if (!loadedSections.contains(sec) || dirtySections.remove(sec)) {
                    if (buildAndSubmitSection(level, sec)) {
                        loadedSections.add(sec);
                        evictionTimers.remove(sec);
                    }
                }
            }
        }
    }

    public int getLoadedSectionCount() {
        return loadedSections.size();
    }

    public void update(ServerLevel level, Collection<PhysicsBody> bodies) {
        int awakeRadius = CommonConfig.TERRAIN_RADIUS_SECTIONS.get();
        Set<SectionPos> desired = new HashSet<>();
        List<SectionPos> bodyCenters = new ArrayList<>();

        for (PhysicsBody body : bodies) {
            if (body.isRemoved() || body.getConfig().motionType() != MotionType.DYNAMIC) {
                continue;
            }
            int radius = body.isAwake() ? awakeRadius : 1;
            SectionPos center = SectionPos.of(BlockPos.containing(body.getPosition()));
            bodyCenters.add(center);
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dy = -radius; dy <= radius; dy++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        int sy = center.y() + dy;
                        if (sy >= level.getMinSection() && sy < level.getMaxSection()) {
                            desired.add(SectionPos.of(center.x() + dx, sy, center.z() + dz));
                        }
                    }
                }
            }
        }

        List<SectionPos> toBuild = new ArrayList<>();
        for (SectionPos sec : desired) {
            evictionTimers.remove(sec);
            boolean needsBuild = !loadedSections.contains(sec) || dirtySections.remove(sec);
            if (needsBuild) {
                toBuild.add(sec);
            }
        }

        if (toBuild.size() > 1 && !bodyCenters.isEmpty()) {
            toBuild.sort(Comparator.comparingInt(sec -> minDistSq(sec, bodyCenters)));
        }

        int builtThisTick = 0;
        for (SectionPos sec : toBuild) {
            if (builtThisTick >= MAX_SECTIONS_BUILT_PER_TICK) {
                break;
            }
            if (buildAndSubmitSection(level, sec)) {
                loadedSections.add(sec);
                builtThisTick++;
            }
        }

        // Evict inactive sections
        Iterator<SectionPos> it = loadedSections.iterator();
        while (it.hasNext()) {
            SectionPos sec = it.next();
            if (desired.contains(sec)) continue;
            int ticks = evictionTimers.getOrDefault(sec, 0) + 1;
            if (ticks >= EVICTION_GRACE_TICKS) {
                it.remove();
                evictionTimers.remove(sec);
                dirtySections.remove(sec);
                physicsThread.enqueue(new PhysicsCommand.RemoveTerrainSection(sec));
            } else {
                evictionTimers.put(sec, ticks);
            }
        }
    }

    private static int minDistSq(SectionPos sec, List<SectionPos> centers) {
        int best = Integer.MAX_VALUE;
        for (SectionPos c : centers) {
            int dx = sec.x() - c.x();
            int dy = sec.y() - c.y();
            int dz = sec.z() - c.z();
            int d = dx * dx + dy * dy + dz * dz;
            if (d < best) best = d;
        }
        return best;
    }

    private boolean buildAndSubmitSection(ServerLevel level, SectionPos sec) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(sec.x(), sec.z());
        if (chunk == null) {
            return false;
        }
        int secIdx = level.getSectionIndexFromSectionY(sec.y());
        if (secIdx < 0 || secIdx >= chunk.getSectionsCount()) {
            return false;
        }
        LevelChunkSection section = chunk.getSection(secIdx);
        if (section.hasOnlyAir()) {
            physicsThread.enqueue(new PhysicsCommand.UpdateTerrainSection(sec, List.of()));
            return true;
        }

        boolean[][][] fullCubes = new boolean[16][16][16];
        List<AABB> boxes = new ArrayList<>();
        BlockPos origin = sec.origin();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (state.isAir()) continue;

                    cursor.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                    VoxelShape shape = state.getCollisionShape(level, cursor);
                    if (shape.isEmpty()) continue;

                    if (shape == Shapes.block()) {
                        fullCubes[x][y][z] = true;
                    } else {
                        for (AABB aabb : shape.toAabbs()) {
                            boxes.add(aabb.move(cursor.getX(), cursor.getY(), cursor.getZ()));
                        }
                    }
                }
            }
        }

        greedyMergeFullCubes(fullCubes, origin, boxes);
        physicsThread.enqueue(new PhysicsCommand.UpdateTerrainSection(sec, boxes));
        return true;
    }

    private static void greedyMergeFullCubes(boolean[][][] grid, BlockPos origin, List<AABB> out) {
        boolean[][][] visited = new boolean[16][16][16];
        int ox = origin.getX();
        int oy = origin.getY();
        int oz = origin.getZ();

        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (!grid[x][y][z] || visited[x][y][z]) continue;

                    int maxX = x + 1;
                    while (maxX < 16 && grid[maxX][y][z] && !visited[maxX][y][z]) {
                        maxX++;
                    }

                    int maxZ = z + 1;
                    outerZ:
                    while (maxZ < 16) {
                        for (int xi = x; xi < maxX; xi++) {
                            if (!grid[xi][y][maxZ] || visited[xi][y][maxZ]) {
                                break outerZ;
                            }
                        }
                        maxZ++;
                    }

                    int maxY = y + 1;
                    outerY:
                    while (maxY < 16) {
                        for (int zi = z; zi < maxZ; zi++) {
                            for (int xi = x; xi < maxX; xi++) {
                                if (!grid[xi][maxY][zi] || visited[xi][maxY][zi]) {
                                    break outerY;
                                }
                            }
                        }
                        maxY++;
                    }

                    for (int yi = y; yi < maxY; yi++) {
                        for (int zi = z; zi < maxZ; zi++) {
                            for (int xi = x; xi < maxX; xi++) {
                                visited[xi][yi][zi] = true;
                            }
                        }
                    }

                    out.add(new AABB(
                            ox + x, oy + y, oz + z,
                            ox + maxX, oy + maxY, oz + maxZ
                    ));
                }
            }
        }
    }
}
