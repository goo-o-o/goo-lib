package com.goo.goo_lib.util.lightning;

import com.goo.goo_lib.common.network.clientbound.LightningPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * Unified client + server entry point for spawning chain lightning bolts, one-shot bursts, and static areas.
 */
public final class LightningUtil {

    private static final List<LightningInstance> ACTIVE = new CopyOnWriteArrayList<>();

    private LightningUtil() {}

    // ── Client Spawning & Lifecycle ────────────────────────────────────────

    /** Spawns a point-to-point lightning bolt on the client. */
    public static LightningInstance spawnPointToPoint(Vec3 start, Vec3 end, LightningConfig config) {
        LightningInstance instance = new LightningInstance(
                LightningInstance.Mode.POINT_TO_POINT, config,
                List.of(start, end), null, -1, null, 0.0F
        );
        ACTIVE.add(instance);
        return instance;
    }

    /** Spawns a point-to-point lightning bolt whose endpoints track live {@link Supplier}s on the client. */
    public static LightningInstance spawnDynamic(Supplier<Vec3> startSupplier, Supplier<Vec3> endSupplier, LightningConfig config) {
        LightningInstance instance = new LightningInstance(
                LightningInstance.Mode.POINT_TO_POINT, config,
                List.of(startSupplier.get(), endSupplier.get()), null, -1, null, 0.0F
        );
        instance.setDynamicStart(startSupplier);
        instance.setDynamicEnd(endSupplier);
        ACTIVE.add(instance);
        return instance;
    }

    /** Spawns a multi-hop chain lightning sequence across {@code points} on the client. */
    public static LightningInstance spawnChain(List<Vec3> points, LightningConfig config) {
        if (points.size() < 2) {
            throw new IllegalArgumentException("Chain lightning requires at least 2 points");
        }
        LightningInstance instance = new LightningInstance(
                LightningInstance.Mode.CHAIN_POINTS, config,
                points, null, -1, null, 0.0F
        );
        ACTIVE.add(instance);
        return instance;
    }

    /** Spawns a multi-hop chain lightning sequence tracking {@code entityIds} on the client. */
    public static LightningInstance spawnEntityChain(int[] entityIds, LightningConfig config) {
        LightningInstance instance = new LightningInstance(
                LightningInstance.Mode.CHAIN_ENTITIES, config,
                List.of(), entityIds, -1, null, 0.0F
        );
        ACTIVE.add(instance);
        return instance;
    }

    /** Fires a one-shot burst of arcs around {@code entityId} (crawling on it and snapping to nearby mobs/blocks). */
    public static LightningInstance spawnBurst(int entityId, LightningConfig config) {
        LightningInstance instance = new LightningInstance(
                LightningInstance.Mode.BURST_ENTITY, config,
                List.of(), null, entityId, null, config.getBurstRadius()
        );
        ACTIVE.add(instance);
        return instance;
    }

    /** Fires a one-shot burst of arcs from {@code center} (snapping to nearby mobs/blocks). */
    public static LightningInstance spawnBurst(Vec3 center, LightningConfig config) {
        LightningInstance instance = new LightningInstance(
                LightningInstance.Mode.BURST_POINT, config,
                List.of(), null, -1, center, config.getBurstRadius()
        );
        ACTIVE.add(instance);
        return instance;
    }

    /** Fires a one-shot burst of arcs inside a spherical {@code radius} around {@code center}. */
    public static LightningInstance spawnArea(Vec3 center, float radius, LightningConfig config) {
        LightningInstance instance = new LightningInstance(
                LightningInstance.Mode.AREA, config,
                List.of(), null, -1, center, radius
        );
        ACTIVE.add(instance);
        return instance;
    }

    /** Clears all active client lightning instances (e.g. on level unload). */
    public static void clear() {
        ACTIVE.clear();
    }

    /** Advances all active lightning instances by one client tick. */
    public static void clientTick() {
        if (ACTIVE.isEmpty()) return;
        ACTIVE.removeIf(LightningInstance::tick);
    }

    /** Returns an unmodifiable view of active lightning instances. */
    public static List<LightningInstance> getActiveInstances() {
        return Collections.unmodifiableList(ACTIVE);
    }

    // ── Server Broadcast Helpers ───────────────────────────────────────────

    /** Broadcasts a point-to-point lightning bolt to players near the midpoint. */
    public static void sendPointToPoint(ServerLevel level, Vec3 start, Vec3 end, LightningConfig config) {
        Vec3 mid = start.add(end).scale(0.5);
        double range = Math.max(96.0, start.distanceTo(end) + 64.0);
        LightningPayload.sendToNear(level, mid, range, LightningPayload.pointToPoint(start, end, config));
    }

    /** Broadcasts a multi-hop point chain to nearby players. */
    public static void sendChain(ServerLevel level, List<Vec3> points, LightningConfig config) {
        if (points.size() < 2) return;
        LightningPayload.sendToNear(level, points.getFirst(), 128.0, LightningPayload.chainPoints(points, config));
    }

    /** Broadcasts a multi-hop entity chain to nearby players. */
    public static void sendEntityChain(ServerLevel level, List<? extends Entity> entities, LightningConfig config) {
        if (entities.size() < 2) return;
        int[] ids = entities.stream().mapToInt(Entity::getId).toArray();
        LightningPayload.sendToNear(level, entities.getFirst().position(), 128.0, LightningPayload.chainEntities(ids, config));
    }

    /** Broadcasts a one-shot burst around {@code entity} to nearby players. */
    public static void sendBurst(ServerLevel level, Entity entity, LightningConfig config) {
        LightningPayload.sendToNear(level, entity.position(), 96.0, LightningPayload.burstEntity(entity.getId(), config));
    }

    /** Broadcasts a one-shot burst at {@code center} to nearby players. */
    public static void sendBurst(ServerLevel level, Vec3 center, LightningConfig config) {
        LightningPayload.sendToNear(level, center, 96.0, LightningPayload.burstPoint(center, config));
    }

    /** Broadcasts a one-shot static area burst around {@code center} to nearby players. */
    public static void sendArea(ServerLevel level, Vec3 center, float radius, LightningConfig config) {
        LightningPayload.sendToNear(level, center, Math.max(96.0, radius + 64.0), LightningPayload.area(center, radius, config));
    }
}
