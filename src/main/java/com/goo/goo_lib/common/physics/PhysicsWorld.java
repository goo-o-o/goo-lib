package com.goo.goo_lib.common.physics;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.event.custom.physics.PhysicsBlockBreakEvent;
import com.goo.goo_lib.common.event.custom.physics.PhysicsBodyCollisionEvent;
import com.goo.goo_lib.common.event.custom.physics.PhysicsExplosionEvent;
import com.goo.goo_lib.common.event.custom.physics.PhysicsImpactSoundEvent;
import com.goo.goo_lib.common.network.clientbound.PhysicsBodyDespawnPayload;
import com.goo.goo_lib.common.network.clientbound.PhysicsBodySpawnPayload;
import com.goo.goo_lib.common.network.clientbound.PhysicsBodySyncPayload;
import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import com.goo.goo_lib.common.physics.api.PhysicsBodyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsConstraint;
import com.goo.goo_lib.common.physics.api.PhysicsConstraintConfig;
import com.goo.goo_lib.common.physics.api.PhysicsContactEvent;
import com.goo.goo_lib.common.physics.api.PhysicsContactListener;
import com.goo.goo_lib.common.physics.api.PhysicsRaycastHit;
import com.goo.goo_lib.common.physics.entity.EntityProxyManager;
import com.goo.goo_lib.common.physics.persistence.PhysicsSavedData;
import com.goo.goo_lib.common.physics.terrain.FluidBuoyancyTracker;
import com.goo.goo_lib.common.physics.terrain.RedstoneTriggerManager;
import com.goo.goo_lib.common.physics.terrain.TerrainCollisionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Per-{@link ServerLevel} facade for the JoltJNI physics simulation.
 */
public final class PhysicsWorld implements AutoCloseable {
    private final ServerLevel level;
    private final PhysicsThread physicsThread;
    private final TerrainCollisionManager terrainManager;
    private final FluidBuoyancyTracker fluidTracker;
    private final EntityProxyManager entityProxyManager;
    private final RedstoneTriggerManager redstoneTriggerManager;

    private final AtomicInteger nextBodyId = new AtomicInteger(1);
    private final AtomicInteger nextConstraintId = new AtomicInteger(1);
    private final AtomicInteger nextCollisionGroupId = new AtomicInteger(1);
    private final Map<Integer, PhysicsBody> bodies = new ConcurrentHashMap<>();
    private final Map<Integer, PhysicsConstraint> constraints = new ConcurrentHashMap<>();
    private final List<PhysicsContactListener> contactListeners = new CopyOnWriteArrayList<>();

    private final Set<Integer> pendingSpawns = ConcurrentHashMap.newKeySet();
    private final List<Integer> pendingDespawns = Collections.synchronizedList(new ArrayList<>());
    private final Set<Integer> previouslyAwake = ConcurrentHashMap.newKeySet();
    private final Map<Integer, Long> lastImpactSoundTick = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Integer> dynamicBodyOrder = new ConcurrentLinkedQueue<>();

    private volatile PhysicsSnapshot lastSnapshot = PhysicsSnapshot.EMPTY;

    public PhysicsWorld(ServerLevel level) {
        this.level = level;
        this.physicsThread = new PhysicsThread(
                level.dimension().location().toString(),
                CommonConfig.PHYSICS_TICK_RATE.get(),
                CommonConfig.JOLT_WORKER_THREADS.get(),
                CommonConfig.MAX_BODIES.get()
        );
        this.terrainManager = new TerrainCollisionManager(physicsThread);
        this.fluidTracker = new FluidBuoyancyTracker(physicsThread);
        this.entityProxyManager = new EntityProxyManager(physicsThread);
        this.redstoneTriggerManager = new RedstoneTriggerManager();
    }

    public ServerLevel getLevel() {
        return level;
    }

    @Nullable
    public PhysicsBody createBody(PhysicsBodyConfig config) {
        if (config.motionType() == MotionType.DYNAMIC) {
            int maxDynamic = CommonConfig.MAX_DYNAMIC_BODIES.get();
            int currentDynamic = countDynamicBodies();
            if (currentDynamic >= maxDynamic) {
                if (!CommonConfig.EVICT_OLDEST_ON_CAP.get()) {
                    return null;
                }
                while (currentDynamic >= maxDynamic) {
                    Integer oldestId = dynamicBodyOrder.poll();
                    if (oldestId == null) {
                        return null;
                    }
                    PhysicsBody oldest = bodies.get(oldestId);
                    if (oldest != null && !oldest.isRemoved() && !oldest.getConfig().persistent()) {
                        removeBody(oldestId);
                        currentDynamic--;
                    }
                }
            }

            // Apply micro-jitter if another dynamic body is at the exact same position to avoid singularities
            Vec3 pos = config.position();
            for (PhysicsBody existing : bodies.values()) {
                if (!existing.isRemoved()
                        && existing.getConfig().motionType() == MotionType.DYNAMIC
                        && existing.getPosition().distanceToSqr(pos) < 0.0004) {
                    double jx = (level.random.nextDouble() - 0.5) * 0.04;
                    double jz = (level.random.nextDouble() - 0.5) * 0.04;
                    config = config.toBuilder().position(pos.add(jx, 0.0, jz)).build();
                    break;
                }
            }
            terrainManager.ensureSectionsImmediate(level, config.position());
        }

        int id = nextBodyId.getAndIncrement();
        PhysicsBody body = new PhysicsBody(id, UUID.randomUUID(), this, config);
        bodies.put(id, body);
        if (config.motionType() == MotionType.DYNAMIC) {
            dynamicBodyOrder.add(id);
        }
        physicsThread.enqueue(new PhysicsCommand.AddBody(id, config));
        if (config.syncToClient()) {
            pendingSpawns.add(id);
        }
        return body;
    }

    private int countDynamicBodies() {
        int count = 0;
        for (PhysicsBody b : bodies.values()) {
            if (!b.isRemoved() && b.getConfig().motionType() == MotionType.DYNAMIC) {
                count++;
            }
        }
        return count;
    }

    @Nullable
    public PhysicsBody getBody(int id) {
        return bodies.get(id);
    }

    public Collection<PhysicsBody> getAllBodies() {
        return Collections.unmodifiableCollection(bodies.values());
    }

    public void removeBody(int id) {
        PhysicsBody removed = bodies.remove(id);
        if (removed != null) {
            removed.markRemoved();
            previouslyAwake.remove(id);
            pendingSpawns.remove(id);
            lastImpactSoundTick.remove(id);
            if (removed.getConfig().syncToClient()) {
                pendingDespawns.add(id);
            }
            physicsThread.enqueue(new PhysicsCommand.RemoveBody(id));
        }
    }

    /**
     * Pauses or resumes the Jolt simulation step for this world (commands & rendering stay active).
     */
    public void setPaused(boolean paused) {
        physicsThread.setPaused(paused);
    }

    /**
     * @return {@code true} if the simulation is currently paused.
     */
    public boolean isPaused() {
        return physicsThread.isPaused();
    }

    /**
     * Advances the simulation by {@code steps} fixed steps while paused.
     */
    public void stepOnce(int steps) {
        physicsThread.requestManualSteps(steps);
    }

    /**
     * Returns all non-removed {@code entityCollidable} bodies whose world bounds intersect {@code queryBox}.
     */
    public List<PhysicsBody> getCollidableBodies(AABB queryBox) {
        if (bodies.isEmpty()) return List.of();
        List<PhysicsBody> out = null;
        for (PhysicsBody body : bodies.values()) {
            if (!body.isRemoved()
                    && body.getConfig().entityCollidable()
                    && body.getWorldBounds().intersects(queryBox)) {
                if (out == null) out = new ArrayList<>(4);
                out.add(body);
            }
        }
        return out != null ? out : List.of();
    }

    /**
     * Returns all non-removed bodies whose world bounds intersect {@code box}.
     */
    public List<PhysicsBody> getBodiesInBox(AABB box) {
        if (bodies.isEmpty()) return List.of();
        List<PhysicsBody> out = null;
        for (PhysicsBody body : bodies.values()) {
            if (!body.isRemoved() && body.getWorldBounds().intersects(box)) {
                if (out == null) out = new ArrayList<>(4);
                out.add(body);
            }
        }
        return out != null ? out : List.of();
    }

    /**
     * Applies an explosion blast impulse + upward lift + random spin to all dynamic bodies
     * within {@code radius * 2.5} of {@code center}, firing {@link PhysicsExplosionEvent}.
     */
    public void applyExplosion(Vec3 center, float radius, float strength, float upwardLift) {
        double maxDist = Math.max(1.0, radius * 2.5);
        double maxDistSq = maxDist * maxDist;
        double mult = CommonConfig.EXPLOSION_IMPULSE_MULTIPLIER.get();

        for (PhysicsBody body : bodies.values()) {
            if (body.isRemoved() || body.getConfig().motionType() != MotionType.DYNAMIC) {
                continue;
            }
            Vec3 diff = body.getPosition().subtract(center);
            double distSq = diff.lengthSqr();
            if (distSq > maxDistSq) continue;

            double dist = Math.sqrt(distSq);
            double falloff = Math.max(0.0, 1.0 - dist / maxDist);
            Vec3 dir = dist > 1e-4 ? diff.scale(1.0 / dist) : new Vec3(0, 1, 0);

            float mass = body.getConfig().mass();
            double impulseMag = strength * falloff * falloff * mass * mult;
            Vec3 impulse = dir.scale(impulseMag).add(0.0, upwardLift * falloff * mass * mult, 0.0);
            Vec3 angImpulse = new Vec3(
                    (level.random.nextDouble() - 0.5) * impulseMag * 0.25,
                    (level.random.nextDouble() - 0.5) * impulseMag * 0.25,
                    (level.random.nextDouble() - 0.5) * impulseMag * 0.25
            );

            PhysicsExplosionEvent evt = new PhysicsExplosionEvent(level, this, body, center, radius, impulse, angImpulse);
            if (!NeoForge.EVENT_BUS.post(evt).isCanceled()) {
                body.activate();
                body.applyImpulse(evt.getImpulse());
                body.applyAngularImpulse(evt.getAngularImpulse());
            }
        }
    }

    /**
     * Applies a radial impulse to all dynamic bodies within {@code radius} (positive = push, negative = pull).
     */
    public void applyRadialForce(Vec3 center, float radius, float strength) {
        double rSq = (double) radius * radius;
        for (PhysicsBody body : bodies.values()) {
            if (body.isRemoved() || body.getConfig().motionType() != MotionType.DYNAMIC) {
                continue;
            }
            Vec3 diff = body.getPosition().subtract(center);
            double distSq = diff.lengthSqr();
            if (distSq > rSq || distSq < 1e-6) continue;
            double dist = Math.sqrt(distSq);
            double falloff = 1.0 - dist / radius;
            Vec3 dir = diff.scale(1.0 / dist);
            body.activate();
            body.applyImpulse(dir.scale(strength * falloff * body.getConfig().mass()));
        }
    }

    /**
     * Applies a uniform force vector (N) to all dynamic bodies intersecting {@code area}.
     */
    public void applyDirectionalForce(AABB area, Vec3 force) {
        for (PhysicsBody body : bodies.values()) {
            if (!body.isRemoved()
                    && body.getConfig().motionType() == MotionType.DYNAMIC
                    && body.getWorldBounds().intersects(area)) {
                body.activate();
                body.applyForce(force);
            }
        }
    }

    public int clearAllBodies() {
        // Remove constraints BEFORE bodies so Jolt never destroys a body with active constraints
        for (Integer cId : new ArrayList<>(constraints.keySet())) {
            removeConstraint(cId);
        }
        int count = 0;
        for (Integer id : new ArrayList<>(bodies.keySet())) {
            removeBody(id);
            count++;
        }
        dynamicBodyOrder.clear();
        return count;
    }

    public void despawnAllOnClients() {
        if (bodies.isEmpty() || level.players().isEmpty()) return;
        int[] ids = bodies.keySet().stream().mapToInt(Integer::intValue).toArray();
        PhysicsBodyDespawnPayload pkt = new PhysicsBodyDespawnPayload(ids);
        for (ServerPlayer player : level.players()) {
            PacketDistributor.sendToPlayer(player, pkt);
        }
    }

    public PhysicsConstraint createConstraint(PhysicsConstraintConfig config) {
        int id = nextConstraintId.getAndIncrement();
        PhysicsConstraint constraint = new PhysicsConstraint(id, this, config);
        constraints.put(id, constraint);
        physicsThread.enqueue(new PhysicsCommand.AddConstraint(id, config));
        return constraint;
    }

    /**
     * Registers a Jolt {@code GroupFilterTable} for articulated assemblies (like ragdolls)
     * so directly jointed limb pairs do not self-collide at their joint anchors.
     */
    public int registerCollisionGroup(int numSubGroups, List<int[]> disabledPairs) {
        int groupId = nextCollisionGroupId.getAndIncrement();
        physicsThread.enqueue(new PhysicsCommand.RegisterCollisionGroup(groupId, numSubGroups, disabledPairs));
        return groupId;
    }

    public void removeConstraint(int id) {
        PhysicsConstraint c = constraints.remove(id);
        if (c != null) {
            c.markRemoved();
            physicsThread.enqueue(new PhysicsCommand.RemoveConstraint(id));
        }
    }

    public void addContactListener(PhysicsContactListener listener) {
        contactListeners.add(listener);
    }

    public void removeContactListener(PhysicsContactListener listener) {
        contactListeners.remove(listener);
    }

    public void enqueue(PhysicsCommand command) {
        physicsThread.enqueue(command);
    }

    public void markBlockDirty(BlockPos pos) {
        terrainManager.markBlockDirty(pos);
    }

    @Nullable
    public PhysicsRaycastHit raycast(Vec3 origin, Vec3 direction, float maxDistance) {
        PhysicsThread.RaycastOutput out = physicsThread.raycast(origin, direction, maxDistance);
        if (out == null) {
            return null;
        }
        PhysicsBody body = out.logicalBodyId() != null ? bodies.get(out.logicalBodyId()) : null;
        return new PhysicsRaycastHit(body, out.hitPos(), out.normal(), out.fraction(), body == null);
    }

    /**
     * Returns world-space {@link VoxelShape}s for nearby {@code entityCollidable} physics bodies
     * so vanilla entities can collide with and stand on them.
     */
    public List<VoxelShape> getCollidableShapes(AABB queryBox) {
        if (bodies.isEmpty()) {
            return List.of();
        }
        List<VoxelShape> shapes = null;
        for (PhysicsBody body : bodies.values()) {
            if (body.isRemoved() || !body.getConfig().entityCollidable()) {
                continue;
            }
            AABB bounds = body.getWorldBounds();
            if (bounds.intersects(queryBox)) {
                if (shapes == null) shapes = new ArrayList<>(4);
                shapes.add(Shapes.create(bounds));
            }
        }
        return shapes != null ? shapes : List.of();
    }

    public void onServerTick() {
        PhysicsSnapshot snapshot = physicsThread.getLatestSnapshot();
        this.lastSnapshot = snapshot;

        // 1. Update body snapshots
        for (Map.Entry<Integer, PhysicsSnapshot.BodyState> entry : snapshot.bodyStates().entrySet()) {
            PhysicsBody body = bodies.get(entry.getKey());
            if (body != null && !body.isRemoved()) {
                PhysicsSnapshot.BodyState s = entry.getValue();
                body.updateFromSnapshot(s.position(), s.rotation(), s.linearVelocity(), s.angularVelocity(), s.worldBounds(), s.awake());
            }
        }

        // 2. Dispatch contact events on server thread + world interactions
        if (!snapshot.contactEvents().isEmpty()) {
            handleWorldContacts(snapshot.contactEvents());
        }

        // 3. Update terrain colliders, fluid samples, entity push impulses, and redstone triggers
        Collection<PhysicsBody> all = bodies.values();
        terrainManager.update(level, all);
        fluidTracker.update(level, all);
        entityProxyManager.update(level, all);
        redstoneTriggerManager.update(level, all);

        // 4. Broadcast spawn/despawn/sync packets to tracking players
        broadcastClientSync();
    }

    private void handleWorldContacts(List<PhysicsContactEvent> events) {
        long gameTick = level.getGameTime();
        boolean soundsEnabled = CommonConfig.ENABLE_IMPACT_SOUNDS.get();
        double minSoundSpeed = CommonConfig.IMPACT_SOUND_MIN_SPEED.get();
        int soundCooldown = CommonConfig.IMPACT_SOUND_COOLDOWN_TICKS.get();
        boolean breakEnabled = CommonConfig.ENABLE_HEAVY_BLOCK_BREAKING.get();
        double minBreakSpeed = CommonConfig.HEAVY_BREAK_MIN_SPEED.get();
        double resistanceFactor = CommonConfig.HEAVY_BREAK_RESISTANCE_FACTOR.get();
        boolean defaultDropItems = CommonConfig.HEAVY_BREAK_DROP_ITEMS.get();

        for (PhysicsContactEvent event : events) {
            for (PhysicsContactListener listener : contactListeners) {
                listener.onContact(event);
            }

            if (event.type() != PhysicsContactEvent.Type.ADDED) {
                continue;
            }

            PhysicsBody bodyA = bodies.get(event.bodyIdA());
            PhysicsBody bodyB = event.bodyIdB() >= 0 ? bodies.get(event.bodyIdB()) : null;
            if (bodyA == null || bodyA.isRemoved()) {
                continue;
            }

            double impactSpeed = bodyB != null
                    ? bodyA.getLinearVelocity().subtract(bodyB.getLinearVelocity()).length()
                    : bodyA.getLinearVelocity().length();

            NeoForge.EVENT_BUS.post(new PhysicsBodyCollisionEvent(
                    this, bodyA, bodyB, event.contactPoint(), event.contactNormal(), impactSpeed, event.penetrationDepth()
            ));

            if (soundsEnabled && impactSpeed >= minSoundSpeed) {
                tryPlayImpactSound(bodyA, impactSpeed, gameTick, soundCooldown);
                if (bodyB != null) {
                    tryPlayImpactSound(bodyB, impactSpeed, gameTick, soundCooldown);
                }
            }

            if (breakEnabled && bodyB == null && bodyA.getConfig().motionType() == MotionType.DYNAMIC && impactSpeed >= minBreakSpeed) {
                tryBreakTerrainBlock(bodyA, event.contactPoint(), event.contactNormal(), impactSpeed, resistanceFactor, defaultDropItems);
            }
        }
    }

    private void tryPlayImpactSound(PhysicsBody body, double impactSpeed, long gameTick, int cooldownTicks) {
        BlockState visual = body.getConfig().visualBlock();
        if (visual == null || visual.isAir()) return;
        Long lastTick = lastImpactSoundTick.get(body.getId());
        if (lastTick != null && (gameTick - lastTick) < cooldownTicks) {
            return;
        }
        SoundType soundType = visual.getSoundType();
        SoundEvent sound = impactSpeed >= 7.0 ? soundType.getPlaceSound() : soundType.getStepSound();
        float volume = (float) Math.min(1.0, (impactSpeed - 1.5) * 0.12);
        float pitch = 0.85f + level.random.nextFloat() * 0.3f;

        PhysicsImpactSoundEvent evt = new PhysicsImpactSoundEvent(level, this, body, sound, volume, pitch, impactSpeed);
        if (!NeoForge.EVENT_BUS.post(evt).isCanceled()) {
            lastImpactSoundTick.put(body.getId(), gameTick);
            Vec3 p = body.getPosition();
            level.playSound(null, p.x, p.y, p.z, evt.getSoundEvent(), SoundSource.BLOCKS, evt.getVolume(), evt.getPitch());
        }
    }

    private void tryBreakTerrainBlock(
            PhysicsBody body,
            Vec3 contactPoint,
            Vec3 contactNormal,
            double impactSpeed,
            double resistanceFactor,
            boolean defaultDropItems
    ) {
        double kineticEnergy = 0.5 * body.getConfig().mass() * impactSpeed * impactSpeed;
        BlockPos hitPos = BlockPos.containing(contactPoint.subtract(contactNormal.scale(0.15)));
        if (!level.isLoaded(hitPos)) return;

        BlockState state = level.getBlockState(hitPos);
        if (state.isAir() || state.getDestroySpeed(level, hitPos) < 0.0f) {
            return;
        }
        double requiredEnergy = Math.max(100.0, state.getBlock().getExplosionResistance() * resistanceFactor);
        if (kineticEnergy < requiredEnergy) {
            return;
        }

        PhysicsBlockBreakEvent evt = new PhysicsBlockBreakEvent(
                level, this, body, hitPos, state, kineticEnergy, requiredEnergy, defaultDropItems
        );
        if (!NeoForge.EVENT_BUS.post(evt).isCanceled() && kineticEnergy >= evt.getRequiredEnergy()) {
            level.destroyBlock(hitPos, evt.isDropItems());
            terrainManager.markBlockDirty(hitPos);
            body.setLinearVelocity(body.getLinearVelocity().scale(0.65));
        }
    }

    private void broadcastClientSync() {
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            pendingSpawns.clear();
            synchronized (pendingDespawns) {
                pendingDespawns.clear();
            }
            return;
        }

        if (!pendingDespawns.isEmpty()) {
            int[] ids;
            synchronized (pendingDespawns) {
                ids = pendingDespawns.stream().mapToInt(Integer::intValue).toArray();
                pendingDespawns.clear();
            }
            PhysicsBodyDespawnPayload despawnPacket = new PhysicsBodyDespawnPayload(ids);
            for (ServerPlayer player : players) {
                PacketDistributor.sendToPlayer(player, despawnPacket);
            }
        }

        if (!pendingSpawns.isEmpty()) {
            List<PhysicsBodySpawnPayload.Entry> spawnEntries = new ArrayList<>();
            for (Integer id : new ArrayList<>(pendingSpawns)) {
                pendingSpawns.remove(id);
                PhysicsBody body = bodies.get(id);
                if (body != null && !body.isRemoved() && body.getConfig().syncToClient()) {
                    spawnEntries.add(toSpawnEntry(body));
                }
            }
            if (!spawnEntries.isEmpty()) {
                PhysicsBodySpawnPayload spawnPacket = new PhysicsBodySpawnPayload(spawnEntries);
                for (ServerPlayer player : players) {
                    PacketDistributor.sendToPlayer(player, spawnPacket);
                }
            }
        }

        double maxDistSq = CommonConfig.SYNC_RANGE_BLOCKS.get();
        maxDistSq *= maxDistSq;

        List<PhysicsBodySyncPayload.Entry> syncEntries = new ArrayList<>();
        for (PhysicsBody body : bodies.values()) {
            if (body.isRemoved() || !body.getConfig().syncToClient()) continue;
            boolean awake = body.isAwake();
            boolean wasAwake = previouslyAwake.contains(body.getId());
            if (awake || wasAwake) {
                if (awake) {
                    previouslyAwake.add(body.getId());
                } else {
                    previouslyAwake.remove(body.getId());
                }
                syncEntries.add(new PhysicsBodySyncPayload.Entry(
                        body.getId(),
                        body.getPosition(),
                        body.getRotation(),
                        awake
                ));
            }
        }

        if (!syncEntries.isEmpty()) {
            for (ServerPlayer player : players) {
                List<PhysicsBodySyncPayload.Entry> nearby = new ArrayList<>();
                for (PhysicsBodySyncPayload.Entry e : syncEntries) {
                    if (player.position().distanceToSqr(e.position()) <= maxDistSq) {
                        nearby.add(e);
                    }
                }
                if (!nearby.isEmpty()) {
                    PacketDistributor.sendToPlayer(player, new PhysicsBodySyncPayload(nearby));
                }
            }
        }
    }

    public void syncAllToPlayer(ServerPlayer player) {
        List<PhysicsBodySpawnPayload.Entry> entries = new ArrayList<>();
        for (PhysicsBody body : bodies.values()) {
            if (!body.isRemoved() && body.getConfig().syncToClient()) {
                entries.add(toSpawnEntry(body));
            }
        }
        if (!entries.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new PhysicsBodySpawnPayload(entries));
        }
    }

    private static PhysicsBodySpawnPayload.Entry toSpawnEntry(PhysicsBody body) {
        return new PhysicsBodySpawnPayload.Entry(
                body.getId(),
                body.getConfig().shape(),
                body.getPosition(),
                body.getRotation(),
                body.getConfig().motionType(),
                body.getConfig().objectLayer(),
                body.getConfig().entityCollidable(),
                Block.getId(body.getConfig().visualBlock()),
                body.getConfig().ragdollVisual()
        );
    }

    public void loadPersistentBodies() {
        PhysicsSavedData data = PhysicsSavedData.getOrCreate(level);
        for (PhysicsBodyConfig cfg : data.getSavedBodies()) {
            createBody(cfg);
        }
    }

    public void savePersistentBodies() {
        PhysicsSavedData data = PhysicsSavedData.getOrCreate(level);
        data.updateFromWorld(bodies.values());
    }

    public WorldStats getStats() {
        PhysicsSnapshot s = lastSnapshot;
        return new WorldStats(bodies.size(), s.activeBodyCount(), terrainManager.getLoadedSectionCount(), s.lastStepMs());
    }

    public record WorldStats(int totalBodies, int activeBodies, int loadedTerrainSections, double lastStepMs) {
    }

    @Override
    public void close() {
        physicsThread.close();
        bodies.clear();
        constraints.clear();
        contactListeners.clear();
    }
}
