package com.goo.goo_lib.common.physics;

import com.github.stephengold.joltjni.AaBox;
import com.github.stephengold.joltjni.Body;
import com.github.stephengold.joltjni.BodyCreationSettings;
import com.github.stephengold.joltjni.BodyInterface;
import com.github.stephengold.joltjni.BodyLockRead;
import com.github.stephengold.joltjni.BodyLockWrite;
import com.github.stephengold.joltjni.BoxShapeSettings;
import com.github.stephengold.joltjni.BroadPhaseLayerInterfaceTable;
import com.github.stephengold.joltjni.CollisionGroup;
import com.github.stephengold.joltjni.ContactManifold;
import com.github.stephengold.joltjni.CustomContactListener;
import com.github.stephengold.joltjni.GroupFilterTable;
import com.github.stephengold.joltjni.JobSystemThreadPool;
import com.github.stephengold.joltjni.Jolt;
import com.github.stephengold.joltjni.MassProperties;
import com.github.stephengold.joltjni.ObjectLayerPairFilterTable;
import com.github.stephengold.joltjni.ObjectVsBroadPhaseLayerFilterTable;
import com.github.stephengold.joltjni.PhysicsSystem;
import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.RRayCast;
import com.github.stephengold.joltjni.RVec3;
import com.github.stephengold.joltjni.RayCastResult;
import com.github.stephengold.joltjni.ShapeRefC;
import com.github.stephengold.joltjni.ShapeResult;
import com.github.stephengold.joltjni.ShapeSettings;
import com.github.stephengold.joltjni.StaticCompoundShapeSettings;
import com.github.stephengold.joltjni.TempAllocatorImpl;
import com.github.stephengold.joltjni.TwoBodyConstraint;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.enumerate.EActivation;
import com.github.stephengold.joltjni.enumerate.EBodyType;
import com.github.stephengold.joltjni.enumerate.EMotionQuality;
import com.github.stephengold.joltjni.enumerate.EMotionType;
import com.github.stephengold.joltjni.enumerate.EOverrideMassProperties;
import com.github.stephengold.joltjni.readonly.ConstAaBox;
import com.github.stephengold.joltjni.readonly.ConstBody;
import com.github.stephengold.joltjni.readonly.ConstBodyLockInterfaceLocking;
import com.github.stephengold.joltjni.readonly.ConstShape;
import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.physics.api.BuoyancyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsBodyConfig;
import com.goo.goo_lib.common.physics.api.PhysicsContactEvent;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Dedicated fixed-timestep simulation thread owning a Jolt {@link PhysicsSystem}.
 * Never touches {@code ServerLevel} or Minecraft world state directly.
 */
public final class PhysicsThread implements AutoCloseable {
    private static final int TEMP_ALLOCATOR_BYTES = 32 * 1024 * 1024;
    private static final int MAX_CONTACT_EVENTS_PER_STEP = 512;
    private static final com.github.stephengold.joltjni.Vec3 UP_NORMAL = new Vec3(0f, 1f, 0f);

    private final PhysicsSystem physicsSystem;
    private final BodyInterface bodyInterface;
    private final TempAllocatorImpl tempAllocator;
    private final JobSystemThreadPool jobSystem;
    private final BroadPhaseLayerInterfaceTable broadPhaseLayers;
    private final ObjectLayerPairFilterTable objectLayerPairs;
    private final ObjectVsBroadPhaseLayerFilterTable objectVsBroadPhase;
    private final CustomContactListener contactListener;

    private final ConcurrentLinkedQueue<PhysicsCommand> commandQueue = new ConcurrentLinkedQueue<>();
    private final AtomicReference<PhysicsSnapshot> latestSnapshot = new AtomicReference<>(PhysicsSnapshot.EMPTY);

    // Physics-thread-only maps (our logical ID <-> Jolt BodyID)
    private final Map<Integer, Integer> logicalToJoltId = new HashMap<>();
    private final Map<Integer, Integer> joltToLogicalId = new ConcurrentHashMap<>();
    private final Map<Integer, BuoyancyConfig> buoyancyConfigs = new HashMap<>();
    private final Map<Integer, PhysicsCommand.FluidSample> activeFluidSamples = new HashMap<>();
    private final Map<Integer, TwoBodyConstraint> constraints = new HashMap<>();
    private final Map<Integer, int[]> constraintBodies = new HashMap<>();
    private final Map<SectionPos, Integer> terrainSectionJoltIds = new HashMap<>();
    private final Map<UUID, Integer> entityProxyJoltIds = new HashMap<>();
    private final Map<Integer, GroupFilterTable> groupFilters = new HashMap<>();
    private final ConcurrentLinkedQueue<PhysicsContactEvent> pendingContacts = new ConcurrentLinkedQueue<>();
    private final AtomicInteger pendingContactCount = new AtomicInteger(0);

    private final float fixedDt;
    private final Vec3 currentGravity = new Vec3(0f, -19.62f, 0f);
    private volatile boolean running = true;
    private volatile boolean paused = false;
    private final AtomicInteger pendingManualSteps = new AtomicInteger(0);
    private long lastUpdateWarnNanos = 0L;
    private final Thread thread;

    public PhysicsThread(String worldName, int tickRateHz, int workerThreads, int maxBodies) {
        this.fixedDt = 1.0f / Math.max(20, tickRateHz);

        this.tempAllocator = new TempAllocatorImpl(TEMP_ALLOCATOR_BYTES);
        int threads = workerThreads > 0 ? workerThreads : Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
        this.jobSystem = new JobSystemThreadPool(Jolt.cMaxPhysicsJobs, Jolt.cMaxPhysicsBarriers, threads);

        this.objectLayerPairs = PhysicsLayers.createObjectLayerPairFilter();
        this.broadPhaseLayers = PhysicsLayers.createBroadPhaseLayerInterface();
        this.objectVsBroadPhase = PhysicsLayers.createObjectVsBroadPhaseLayerFilter(broadPhaseLayers, objectLayerPairs);

        this.physicsSystem = new PhysicsSystem();
        int maxPairs = Math.max(4096, maxBodies * 4);
        int maxConstraints = Math.max(2048, maxBodies * 2);
        this.physicsSystem.init(maxBodies, 0, maxPairs, maxConstraints, broadPhaseLayers, objectVsBroadPhase, objectLayerPairs);
        this.physicsSystem.setGravity(currentGravity);

        this.bodyInterface = physicsSystem.getBodyInterface();
        this.contactListener = new CustomContactListener() {
            @Override
            public void onContactAdded(long body1Va, long body2Va, long manifoldVa, long settingsVa) {
                recordContact(PhysicsContactEvent.Type.ADDED, body1Va, body2Va, manifoldVa);
            }

            @Override
            public void onContactPersisted(long body1Va, long body2Va, long manifoldVa, long settingsVa) {
                recordContact(PhysicsContactEvent.Type.PERSISTED, body1Va, body2Va, manifoldVa);
            }
        };
        this.physicsSystem.setContactListener(contactListener);

        this.thread = new Thread(this::runLoop, "GLib-Physics-" + worldName);
        this.thread.setDaemon(true);
        this.thread.start();
    }

    public void enqueue(PhysicsCommand command) {
        if (running) {
            commandQueue.add(command);
        }
    }

    public PhysicsSnapshot getLatestSnapshot() {
        return latestSnapshot.get();
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public boolean isPaused() {
        return paused;
    }

    public void requestManualSteps(int steps) {
        if (steps > 0) {
            pendingManualSteps.addAndGet(steps);
        }
    }

    @Nullable
    public RaycastOutput raycast(net.minecraft.world.phys.Vec3 origin, net.minecraft.world.phys.Vec3 direction, float maxDistance) {
        if (!running) {
            return null;
        }
        RVec3 jOrigin = JoltMath.toRVec3(origin);
        Vec3 jDir = JoltMath.toVec3(direction.normalize().scale(maxDistance));
        RRayCast ray = new RRayCast(jOrigin, jDir);
        RayCastResult hit = new RayCastResult();
        boolean found = physicsSystem.getNarrowPhaseQuery().castRay(ray, hit);
        if (!found) {
            return null;
        }
        int joltBodyId = hit.getBodyId();
        Integer logicalId = joltToLogicalId.get(joltBodyId);
        float fraction = hit.getFraction();
        net.minecraft.world.phys.Vec3 hitPos = origin.add(direction.normalize().scale(maxDistance * fraction));

        net.minecraft.world.phys.Vec3 normal = new net.minecraft.world.phys.Vec3(0, 1, 0);
        try (BodyLockRead lock = new BodyLockRead(physicsSystem.getBodyLockInterface(), joltBodyId)) {
            if (lock.succeeded()) {
                ConstBody body = lock.getBody();
                Vec3 n = body.getWorldSpaceSurfaceNormal(hit.getSubShapeId2(), JoltMath.toRVec3(hitPos));
                normal = JoltMath.toMcVec3(n);
            }
        }
        return new RaycastOutput(logicalId, hitPos, normal, fraction);
    }

    public record RaycastOutput(@Nullable Integer logicalBodyId, net.minecraft.world.phys.Vec3 hitPos, net.minecraft.world.phys.Vec3 normal, float fraction) {
    }

    private void runLoop() {
        long stepNanos = (long) (fixedDt * 1_000_000_000L);
        long nextTick = System.nanoTime();

        while (running) {
            long start = System.nanoTime();
            try {
                stepOnce();
            } catch (Throwable t) {
                GooLib.LOGGER.error("Error during Jolt physics step", t);
            }
            long elapsed = System.nanoTime() - start;

            nextTick += stepNanos;
            long now = System.nanoTime();
            if (nextTick < now - stepNanos * 4) {
                // Clamp accumulator to avoid spiral of death after a stall
                nextTick = now;
            }
            long sleepNanos = nextTick - now;
            if (sleepNanos > 0) {
                try {
                    long millis = sleepNanos / 1_000_000L;
                    int nanos = (int) (sleepNanos % 1_000_000L);
                    Thread.sleep(millis, nanos);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void stepOnce() {
        long t0 = System.nanoTime();
        drainCommands();
        boolean shouldStep = !paused || pendingManualSteps.getAndUpdate(v -> v > 0 ? v - 1 : 0) > 0;
        if (shouldStep) {
            applyBuoyancy();
            int err = physicsSystem.update(fixedDt, 1, tempAllocator, jobSystem);
            if (err != 0) {
                long now = System.nanoTime();
                if (now - lastUpdateWarnNanos > 2_000_000_000L) {
                    lastUpdateWarnNanos = now;
                    GooLib.LOGGER.warn("Jolt physicsSystem.update returned error bitmask: 0x{}", Integer.toHexString(err));
                }
            }
        }

        publishSnapshot((System.nanoTime() - t0) / 1_000_000.0);
    }

    private void drainCommands() {
        PhysicsCommand cmd;
        while ((cmd = commandQueue.poll()) != null) {
            switch (cmd) {
                case PhysicsCommand.AddBody c -> handleAddBody(c);
                case PhysicsCommand.RemoveBody c -> handleRemoveBody(c.bodyId());
                case PhysicsCommand.ApplyForce c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) bodyInterface.addForce(jId, JoltMath.toVec3(c.force()));
                }
                case PhysicsCommand.ApplyImpulse c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) bodyInterface.addImpulse(jId, JoltMath.toVec3(c.impulse()));
                }
                case PhysicsCommand.ApplyImpulseAtPoint c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) bodyInterface.addImpulse(jId, JoltMath.toVec3(c.impulse()), JoltMath.toRVec3(c.worldPoint()));
                }
                case PhysicsCommand.ApplyTorque c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) bodyInterface.addTorque(jId, JoltMath.toVec3(c.torque()));
                }
                case PhysicsCommand.ApplyAngularImpulse c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) bodyInterface.addAngularImpulse(jId, JoltMath.toVec3(c.impulse()));
                }
                case PhysicsCommand.SetBodyTransform c -> handleSetTransform(c);
                case PhysicsCommand.SetLinearVelocity c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) bodyInterface.setLinearVelocity(jId, JoltMath.toVec3(c.velocity()));
                }
                case PhysicsCommand.SetAngularVelocity c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) bodyInterface.setAngularVelocity(jId, JoltMath.toVec3(c.velocity()));
                }
                case PhysicsCommand.SetMotionType c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) {
                        bodyInterface.setMotionType(jId, c.motionType().toJolt(), c.activate() ? EActivation.Activate : EActivation.DontActivate);
                    }
                }
                case PhysicsCommand.ActivateBody c -> {
                    Integer jId = logicalToJoltId.get(c.bodyId());
                    if (jId != null) bodyInterface.activateBody(jId);
                }
                case PhysicsCommand.AddConstraint c -> handleAddConstraint(c);
                case PhysicsCommand.RemoveConstraint c -> handleRemoveConstraint(c.constraintId());
                case PhysicsCommand.UpdateTerrainSection c -> handleUpdateTerrainSection(c);
                case PhysicsCommand.RemoveTerrainSection c -> handleRemoveTerrainSection(c.sectionPos());
                case PhysicsCommand.UpsertEntityProxy c -> handleUpsertEntityProxy(c);
                case PhysicsCommand.RemoveEntityProxy c -> handleRemoveEntityProxy(c.entityUuid());
                case PhysicsCommand.UpdateFluidSamples c -> {
                    activeFluidSamples.clear();
                    activeFluidSamples.putAll(c.samples());
                }
                case PhysicsCommand.SetGravity c -> {
                    Vec3 g = JoltMath.toVec3(c.gravity());
                    currentGravity.set(g);
                    physicsSystem.setGravity(g);
                }
                case PhysicsCommand.WakeBodiesInBox c -> handleWakeBodiesInBox(c.box());
                case PhysicsCommand.RegisterCollisionGroup c -> handleRegisterCollisionGroup(c);
            }
        }
    }

    private void handleAddBody(PhysicsCommand.AddBody cmd) {
        PhysicsBodyConfig cfg = cmd.config();
        ShapeSettings shapeSettings = cfg.shape().toJoltShapeSettings();
        ShapeResult result = shapeSettings.create();
        if (result.hasError()) {
            GooLib.LOGGER.error("Failed to create Jolt shape for body {}: {}", cmd.bodyId(), result.getError());
            return;
        }
        try (ShapeRefC shapeRef = result.get()) {
            BodyCreationSettings bcs = new BodyCreationSettings(
                    shapeRef,
                    JoltMath.toRVec3(cfg.position()),
                    JoltMath.toQuat(cfg.rotation()),
                    cfg.motionType().toJolt(),
                    cfg.objectLayer()
            );
            bcs.setFriction(cfg.friction());
            bcs.setRestitution(cfg.restitution());
            bcs.setLinearDamping(cfg.linearDamping());
            bcs.setAngularDamping(cfg.angularDamping());
            bcs.setGravityFactor(cfg.gravityFactor());
            bcs.setLinearVelocity(JoltMath.toVec3(cfg.linearVelocity()));
            bcs.setAngularVelocity(JoltMath.toVec3(cfg.angularVelocity()));
            bcs.setEnhancedInternalEdgeRemoval(true);
            if (cfg.useCcd()) {
                bcs.setMotionQuality(EMotionQuality.LinearCast);
            }
            if (cfg.motionType() == com.goo.goo_lib.common.physics.api.MotionType.DYNAMIC) {
                bcs.setOverrideMassProperties(EOverrideMassProperties.CalculateInertia);
                MassProperties mp = new MassProperties();
                mp.setMass(Math.max(0.01f, cfg.mass()));
                bcs.setMassPropertiesOverride(mp);
            }
            if (cfg.objectLayer() == PhysicsLayers.SENSOR) {
                bcs.setIsSensor(true);
            }
            if (cfg.collisionGroupId() >= 0) {
                GroupFilterTable filter = groupFilters.get(cfg.collisionGroupId());
                if (filter != null) {
                    bcs.setCollisionGroup(new CollisionGroup(filter, cfg.collisionGroupId(), cfg.collisionSubGroupId()));
                }
            }

            EActivation activation = cfg.motionType() == com.goo.goo_lib.common.physics.api.MotionType.STATIC
                    ? EActivation.DontActivate
                    : EActivation.Activate;
            int joltId = bodyInterface.createAndAddBody(bcs, activation);
            if (joltId != Jolt.cInvalidBodyId) {
                logicalToJoltId.put(cmd.bodyId(), joltId);
                joltToLogicalId.put(joltId, cmd.bodyId());
                if (cfg.buoyancy().enabled()) {
                    buoyancyConfigs.put(cmd.bodyId(), cfg.buoyancy());
                }
            }
        }
    }

    private void handleRemoveBody(int logicalId) {
        // Remove any constraints referencing this body first so Jolt never destroys a constrained body
        List<Integer> toRemoveConstraints = null;
        for (Map.Entry<Integer, int[]> entry : constraintBodies.entrySet()) {
            int[] pair = entry.getValue();
            if (pair[0] == logicalId || pair[1] == logicalId) {
                if (toRemoveConstraints == null) toRemoveConstraints = new ArrayList<>(4);
                toRemoveConstraints.add(entry.getKey());
            }
        }
        if (toRemoveConstraints != null) {
            for (Integer cId : toRemoveConstraints) {
                handleRemoveConstraint(cId);
            }
        }

        Integer joltId = logicalToJoltId.remove(logicalId);
        buoyancyConfigs.remove(logicalId);
        activeFluidSamples.remove(logicalId);
        if (joltId != null) {
            joltToLogicalId.remove(joltId);
            bodyInterface.removeBody(joltId);
            bodyInterface.destroyBody(joltId);
        }
    }

    private void handleSetTransform(PhysicsCommand.SetBodyTransform cmd) {
        Integer jId = logicalToJoltId.get(cmd.bodyId());
        if (jId == null) return;
        EActivation act = cmd.activate() ? EActivation.Activate : EActivation.DontActivate;
        if (cmd.pos() != null && cmd.rot() != null) {
            bodyInterface.setPositionAndRotation(jId, JoltMath.toRVec3(cmd.pos()), JoltMath.toQuat(cmd.rot()), act);
        } else if (cmd.pos() != null) {
            bodyInterface.setPosition(jId, JoltMath.toRVec3(cmd.pos()), act);
        } else if (cmd.rot() != null) {
            bodyInterface.setPositionAndRotation(jId, bodyInterface.getPosition(jId), JoltMath.toQuat(cmd.rot()), act);
        }
    }

    private void handleAddConstraint(PhysicsCommand.AddConstraint cmd) {
        Integer jA = logicalToJoltId.get(cmd.config().bodyIdA());
        Integer jB = logicalToJoltId.get(cmd.config().bodyIdB());
        if (jA == null || jB == null) return;

        ConstBodyLockInterfaceLocking bli = physicsSystem.getBodyLockInterface();
        try (BodyLockWrite lockA = new BodyLockWrite(bli, jA);
             BodyLockWrite lockB = new BodyLockWrite(bli, jB)) {
            if (lockA.succeeded() && lockB.succeeded()) {
                Body bA = lockA.getBody();
                Body bB = lockB.getBody();
                TwoBodyConstraint constraint = cmd.config().toJoltSettings().create(bA, bB);
                physicsSystem.addConstraint(constraint);
                constraints.put(cmd.constraintId(), constraint);
                constraintBodies.put(cmd.constraintId(), new int[]{cmd.config().bodyIdA(), cmd.config().bodyIdB()});
            }
        }
    }

    private void handleRemoveConstraint(int constraintId) {
        constraintBodies.remove(constraintId);
        TwoBodyConstraint c = constraints.remove(constraintId);
        if (c != null) {
            physicsSystem.removeConstraint(c);
        }
    }

    private void handleUpdateTerrainSection(PhysicsCommand.UpdateTerrainSection cmd) {
        handleRemoveTerrainSection(cmd.sectionPos());
        if (cmd.boxes().isEmpty()) {
            return;
        }
        int ox = cmd.sectionPos().minBlockX();
        int oy = cmd.sectionPos().minBlockY();
        int oz = cmd.sectionPos().minBlockZ();

        StaticCompoundShapeSettings compound = new StaticCompoundShapeSettings();
        for (AABB box : cmd.boxes()) {
            float hx = (float) Math.max(0.005, (box.maxX - box.minX) * 0.5);
            float hy = (float) Math.max(0.005, (box.maxY - box.minY) * 0.5);
            float hz = (float) Math.max(0.005, (box.maxZ - box.minZ) * 0.5);
            float convexRadius = Math.min(0.05f, Math.min(hx, Math.min(hy, hz)) * 0.4f);
            Vec3 localCenter = new Vec3(
                    (float) ((box.minX + box.maxX) * 0.5 - ox),
                    (float) ((box.minY + box.maxY) * 0.5 - oy),
                    (float) ((box.minZ + box.maxZ) * 0.5 - oz)
            );
            compound.addShape(localCenter, Quat.sIdentity(), new BoxShapeSettings(hx, hy, hz, convexRadius));
        }
        ShapeResult res = compound.create();
        if (res.hasError()) {
            GooLib.LOGGER.warn("Terrain compound shape error for section {}: {}", cmd.sectionPos(), res.getError());
            return;
        }
        try (ShapeRefC shapeRef = res.get()) {
            BodyCreationSettings bcs = new BodyCreationSettings(
                    shapeRef,
                    new RVec3((double) ox, (double) oy, (double) oz),
                    Quat.sIdentity(),
                    EMotionType.Static,
                    PhysicsLayers.STATIC_TERRAIN
            );
            bcs.setFriction(0.6f);
            bcs.setRestitution(0.1f);
            bcs.setEnhancedInternalEdgeRemoval(true);
            int joltId = bodyInterface.createAndAddBody(bcs, EActivation.DontActivate);
            if (joltId != Jolt.cInvalidBodyId) {
                terrainSectionJoltIds.put(cmd.sectionPos(), joltId);
                physicsSystem.optimizeBroadPhase();
            }
        }
    }

    private void handleRegisterCollisionGroup(PhysicsCommand.RegisterCollisionGroup cmd) {
        GroupFilterTable filter = new GroupFilterTable(Math.max(1, cmd.numSubGroups()));
        for (int[] pair : cmd.disabledPairs()) {
            if (pair.length >= 2 && pair[0] != pair[1]) {
                filter.disableCollision(pair[0], pair[1]);
            }
        }
        groupFilters.put(cmd.groupId(), filter);
    }

    private void handleWakeBodiesInBox(AABB box) {
        ConstBodyLockInterfaceLocking bli = physicsSystem.getBodyLockInterface();
        for (Integer jId : logicalToJoltId.values()) {
            boolean shouldActivate = false;
            try (BodyLockRead lock = new BodyLockRead(bli, jId)) {
                if (lock.succeeded()) {
                    ConstBody body = lock.getBody();
                    if (body.isDynamic() && !body.isActive()) {
                        ConstAaBox b = body.getWorldSpaceBounds();
                        Vec3 min = b.getMin();
                        Vec3 max = b.getMax();
                        if (max.getX() >= box.minX && min.getX() <= box.maxX
                                && max.getY() >= box.minY && min.getY() <= box.maxY
                                && max.getZ() >= box.minZ && min.getZ() <= box.maxZ) {
                            shouldActivate = true;
                        }
                    }
                }
            }
            if (shouldActivate) {
                bodyInterface.activateBody(jId);
            }
        }
    }

    private void handleRemoveTerrainSection(SectionPos pos) {
        Integer oldId = terrainSectionJoltIds.remove(pos);
        if (oldId != null) {
            bodyInterface.removeBody(oldId);
            bodyInterface.destroyBody(oldId);
        }
    }

    private void handleUpsertEntityProxy(PhysicsCommand.UpsertEntityProxy cmd) {
        AABB b = cmd.bounds();
        float hx = (float) Math.max(0.05, (b.maxX - b.minX) * 0.5);
        float hy = (float) Math.max(0.05, (b.maxY - b.minY) * 0.5);
        float hz = (float) Math.max(0.05, (b.maxZ - b.minZ) * 0.5);
        RVec3 center = new RVec3((b.minX + b.maxX) * 0.5, (b.minY + b.maxY) * 0.5, (b.minZ + b.maxZ) * 0.5);

        Integer existingId = entityProxyJoltIds.get(cmd.entityUuid());
        if (existingId == null) {
            ShapeResult res = new BoxShapeSettings(hx, hy, hz).create();
            if (res.hasError()) return;
            try (ShapeRefC shapeRef = res.get()) {
                BodyCreationSettings bcs = new BodyCreationSettings(
                        shapeRef, center, Quat.sIdentity(), EMotionType.Kinematic, PhysicsLayers.KINEMATIC_ENTITY
                );
                int joltId = bodyInterface.createAndAddBody(bcs, EActivation.Activate);
                if (joltId != Jolt.cInvalidBodyId) {
                    entityProxyJoltIds.put(cmd.entityUuid(), joltId);
                }
            }
        } else {
            bodyInterface.activateBody(existingId);
            bodyInterface.moveKinematic(existingId, center, Quat.sIdentity(), 0.05f);
        }
    }

    private void handleRemoveEntityProxy(UUID uuid) {
        Integer jId = entityProxyJoltIds.remove(uuid);
        if (jId != null) {
            bodyInterface.removeBody(jId);
            bodyInterface.destroyBody(jId);
        }
    }

    private void applyBuoyancy() {
        if (activeFluidSamples.isEmpty()) return;
        ConstBodyLockInterfaceLocking bli = physicsSystem.getBodyLockInterface();
        for (Map.Entry<Integer, PhysicsCommand.FluidSample> entry : activeFluidSamples.entrySet()) {
            int logicalId = entry.getKey();
            Integer jId = logicalToJoltId.get(logicalId);
            BuoyancyConfig cfg = buoyancyConfigs.get(logicalId);
            if (jId == null || cfg == null || !cfg.enabled()) continue;

            PhysicsCommand.FluidSample sample = entry.getValue();
            try (BodyLockWrite lock = new BodyLockWrite(bli, jId)) {
                if (lock.succeeded()) {
                    Body body = lock.getBody();
                    if (body.isActive() && body.isDynamic()) {
                        RVec3 pos = body.getPosition();
                        RVec3 surfacePos = new RVec3(pos.xx(), sample.surfaceY(), pos.zz());
                        body.applyBuoyancyImpulse(
                                surfacePos,
                                UP_NORMAL,
                                cfg.buoyancyFactor(),
                                cfg.linearDrag(),
                                cfg.angularDrag(),
                                JoltMath.toVec3(sample.flowVelocity()),
                                currentGravity,
                                fixedDt
                        );
                        if (sample.verticalBubbleAccel() != 0.0f) {
                            float invMass = body.getMotionProperties().getInverseMass();
                            if (invMass > 0.0f) {
                                float mass = 1.0f / invMass;
                                body.addForce(0.0f, mass * sample.verticalBubbleAccel(), 0.0f);
                            }
                        }
                    }
                }
            }
        }
    }

    private void publishSnapshot(double stepMs) {
        Map<Integer, PhysicsSnapshot.BodyState> states = new HashMap<>(logicalToJoltId.size());
        int activeCount = 0;
        ConstBodyLockInterfaceLocking bli = physicsSystem.getBodyLockInterface();
        for (Map.Entry<Integer, Integer> entry : logicalToJoltId.entrySet()) {
            int logicalId = entry.getKey();
            int jId = entry.getValue();
            try (BodyLockRead lock = new BodyLockRead(bli, jId)) {
                if (lock.succeeded()) {
                    ConstBody body = lock.getBody();
                    boolean awake = body.isActive();
                    if (awake) activeCount++;
                    ConstAaBox bounds = body.getWorldSpaceBounds();
                    com.github.stephengold.joltjni.Vec3 min = bounds.getMin();
                    com.github.stephengold.joltjni.Vec3 max = bounds.getMax();
                    AABB mcBounds = new AABB(min.getX(), min.getY(), min.getZ(), max.getX(), max.getY(), max.getZ());
                    states.put(logicalId, new PhysicsSnapshot.BodyState(
                            JoltMath.toMcVec3(body.getPosition()),
                            JoltMath.toJomlQuat(body.getRotation()),
                            JoltMath.toMcVec3(body.getLinearVelocity()),
                            JoltMath.toMcVec3(body.getAngularVelocity()),
                            mcBounds,
                            awake
                    ));
                }
            }
        }
        List<PhysicsContactEvent> contacts = new ArrayList<>(Math.min(MAX_CONTACT_EVENTS_PER_STEP, pendingContacts.size()));
        PhysicsContactEvent evt;
        while ((evt = pendingContacts.poll()) != null) {
            contacts.add(evt);
        }
        pendingContactCount.set(0);
        latestSnapshot.set(new PhysicsSnapshot(states, contacts, stepMs, activeCount, logicalToJoltId.size()));
    }

    private void recordContact(PhysicsContactEvent.Type type, long body1Va, long body2Va, long manifoldVa) {
        if (pendingContactCount.get() >= MAX_CONTACT_EVENTS_PER_STEP) {
            return;
        }
        try {
            Body b1 = new Body(body1Va);
            Body b2 = new Body(body2Va);
            Integer idA = joltToLogicalId.get(b1.getId());
            Integer idB = joltToLogicalId.get(b2.getId());
            if (idA == null && idB == null) return;

            if (pendingContactCount.incrementAndGet() > MAX_CONTACT_EVENTS_PER_STEP) {
                return;
            }
            ContactManifold manifold = new ContactManifold(manifoldVa);
            net.minecraft.world.phys.Vec3 point = JoltMath.toMcVec3(manifold.getBaseOffset());
            net.minecraft.world.phys.Vec3 normal = JoltMath.toMcVec3(manifold.getWorldSpaceNormal());
            float depth = manifold.getPenetrationDepth();
            pendingContacts.add(new PhysicsContactEvent(
                    type,
                    idA != null ? idA : -1,
                    idB != null ? idB : -1,
                    point,
                    normal,
                    depth
            ));
        } catch (Throwable ignored) {
            // Never allow an exception to escape a Jolt worker thread JNI callback
        }
    }

    @Override
    public void close() {
        running = false;
        try {
            thread.join(2000);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (thread.isAlive()) {
            GooLib.LOGGER.warn("PhysicsThread '{}' did not terminate within 2s; detaching native resources to avoid crash", thread.getName());
            return;
        }
        for (TwoBodyConstraint c : constraints.values()) {
            physicsSystem.removeConstraint(c);
        }
        constraints.clear();
        constraintBodies.clear();
        groupFilters.clear();
        physicsSystem.removeAllBodies();
        physicsSystem.destroyAllBodies();
        logicalToJoltId.clear();
        joltToLogicalId.clear();
        terrainSectionJoltIds.clear();
        entityProxyJoltIds.clear();

        physicsSystem.close();
        jobSystem.close();
        tempAllocator.close();
    }
}
