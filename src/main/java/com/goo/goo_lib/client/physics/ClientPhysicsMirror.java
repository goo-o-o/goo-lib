package com.goo.goo_lib.client.physics;

import com.goo.goo_lib.common.network.clientbound.PhysicsBodySpawnPayload;
import com.goo.goo_lib.common.network.clientbound.PhysicsBodySyncPayload;
import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsShape;
import com.goo.goo_lib.common.physics.collision.OrientedShapeCollider;
import com.goo.goo_lib.common.physics.ragdoll.RagdollVisual;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side mirror of server-authoritative physics bodies with {@code partialTick} interpolation.
 * Keeps zero client-only class references so it can be safely queried from shared mixins.
 */
public final class ClientPhysicsMirror {
    private static final Map<Integer, MirroredBody> BODIES = new ConcurrentHashMap<>();

    private ClientPhysicsMirror() {
    }

    public static void handleSpawn(List<PhysicsBodySpawnPayload.Entry> entries) {
        for (PhysicsBodySpawnPayload.Entry e : entries) {
            BODIES.put(e.bodyId(), new MirroredBody(
                    e.bodyId(), e.shape(), e.position(), e.rotation(),
                    e.motionType(), e.objectLayer(), e.entityCollidable(),
                    Block.stateById(e.visualBlockId()), e.ragdollVisual()
            ));
        }
    }

    public static void handleDespawn(int[] ids) {
        for (int id : ids) {
            BODIES.remove(id);
        }
    }

    public static void handleSync(List<PhysicsBodySyncPayload.Entry> entries) {
        for (PhysicsBodySyncPayload.Entry e : entries) {
            MirroredBody body = BODIES.get(e.bodyId());
            if (body != null) {
                body.update(e.position(), e.rotation(), e.awake());
            }
        }
    }

    public static void clear() {
        BODIES.clear();
    }

    public static void clientTick() {
        for (MirroredBody body : BODIES.values()) {
            body.tick();
        }
    }

    public static Collection<MirroredBody> getBodies() {
        return Collections.unmodifiableCollection(BODIES.values());
    }

    @Nullable
    public static InterpolatedTransform getInterpolatedTransform(int bodyId, float partialTick) {
        MirroredBody body = BODIES.get(bodyId);
        return body != null ? body.interpolate(partialTick) : null;
    }

    public record RaycastHit(MirroredBody body, double distance) {
    }

    /**
     * Oriented local-space raycast against mirrored client physics bodies for selection outlines.
     */
    @Nullable
    public static RaycastHit raycast(Vec3 eye, Vec3 look, double maxDist, float partialTick) {
        if (BODIES.isEmpty()) return null;
        Vec3 dir = look.normalize();
        MirroredBody bestBody = null;
        double bestDist = maxDist;

        for (MirroredBody body : BODIES.values()) {
            InterpolatedTransform tx = body.interpolate(partialTick);
            Vector3f localOrigin = new Vector3f(
                    (float) (eye.x - tx.position().x),
                    (float) (eye.y - tx.position().y),
                    (float) (eye.z - tx.position().z)
            );
            Vector3f localDir = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
            Quaternionf invRot = new Quaternionf(tx.rotation()).conjugate();
            invRot.transform(localOrigin);
            invRot.transform(localDir);

            double t = OrientedShapeCollider.raycastShape(localOrigin, localDir, body.shape);
            if (t >= 0.0 && t < bestDist) {
                bestDist = t;
                bestBody = body;
            }
        }
        return bestBody != null ? new RaycastHit(bestBody, bestDist) : null;
    }

    public static List<MirroredBody> getCollidableBodies(AABB queryBox) {
        if (BODIES.isEmpty()) {
            return List.of();
        }
        List<MirroredBody> out = null;
        for (MirroredBody body : BODIES.values()) {
            if (body.entityCollidable && body.worldBounds.intersects(queryBox)) {
                if (out == null) out = new ArrayList<>(4);
                out.add(body);
            }
        }
        return out != null ? out : List.of();
    }

    public static List<VoxelShape> getCollidableShapes(AABB queryBox) {
        if (BODIES.isEmpty()) {
            return List.of();
        }
        List<VoxelShape> shapes = null;
        for (MirroredBody body : BODIES.values()) {
            if (!body.entityCollidable) continue;
            AABB bounds = body.worldBounds;
            if (bounds.intersects(queryBox)) {
                if (shapes == null) shapes = new ArrayList<>(4);
                shapes.add(Shapes.create(bounds));
            }
        }
        return shapes != null ? shapes : List.of();
    }

    public record InterpolatedTransform(Vec3 position, Quaternionf rotation) {
    }

    public static final class MirroredBody {
        public final int id;
        public final PhysicsShape shape;
        public final MotionType motionType;
        public final int objectLayer;
        public final boolean entityCollidable;
        public final BlockState visualBlock;
        @Nullable
        public final RagdollVisual ragdollVisual;

        private Vec3 prevPos;
        private Vec3 currPos;
        private Vec3 targetPos;
        private Quaternionf prevRot;
        private Quaternionf currRot;
        private Quaternionf targetRot;
        private volatile boolean awake;
        private volatile AABB worldBounds;

        private MirroredBody(
                int id,
                PhysicsShape shape,
                Vec3 pos,
                Quaternionf rot,
                MotionType motionType,
                int objectLayer,
                boolean entityCollidable,
                BlockState visualBlock,
                @Nullable RagdollVisual ragdollVisual
        ) {
            this.id = id;
            this.shape = shape;
            this.motionType = motionType;
            this.objectLayer = objectLayer;
            this.entityCollidable = entityCollidable;
            this.visualBlock = visualBlock;
            this.ragdollVisual = ragdollVisual;
            this.prevPos = pos;
            this.currPos = pos;
            this.targetPos = pos;
            this.prevRot = new Quaternionf(rot);
            this.currRot = new Quaternionf(rot);
            this.targetRot = new Quaternionf(rot);
            this.awake = motionType != MotionType.STATIC;
            this.worldBounds = computeBounds(pos, rot, shape);
        }

        private synchronized void update(Vec3 pos, Quaternionf rot, boolean awake) {
            this.targetPos = pos;
            this.targetRot = new Quaternionf(rot);
            this.awake = awake;
            this.worldBounds = computeBounds(pos, rot, shape);
        }

        private synchronized void tick() {
            this.prevPos = this.currPos;
            this.prevRot = new Quaternionf(this.currRot);
            double distSq = this.currPos.distanceToSqr(this.targetPos);
            if (distSq > 16.0 || (!this.awake && distSq < 0.0004)) {
                this.currPos = this.targetPos;
                this.currRot = new Quaternionf(this.targetRot);
            } else {
                this.currPos = this.currPos.lerp(this.targetPos, 0.85);
                this.currRot = new Quaternionf(this.currRot).slerp(this.targetRot, 0.85f);
            }
        }

        public synchronized InterpolatedTransform interpolate(float partialTick) {
            Vec3 p = prevPos.lerp(currPos, partialTick);
            Quaternionf r = new Quaternionf(prevRot).slerp(currRot, partialTick);
            return new InterpolatedTransform(p, r);
        }

        public synchronized Vec3 getCurrentPos() {
            return currPos;
        }

        public synchronized Quaternionf getCurrentRot() {
            return new Quaternionf(currRot);
        }

        public boolean isAwake() {
            return awake;
        }

        private static AABB computeBounds(Vec3 pos, Quaternionf rot, PhysicsShape shape) {
            Vector3f half = shape.approximateHalfExtents();
            Matrix3f m = new Matrix3f().rotation(rot);
            double ex = Math.abs(m.m00) * half.x + Math.abs(m.m10) * half.y + Math.abs(m.m20) * half.z;
            double ey = Math.abs(m.m01) * half.x + Math.abs(m.m11) * half.y + Math.abs(m.m21) * half.z;
            double ez = Math.abs(m.m02) * half.x + Math.abs(m.m12) * half.y + Math.abs(m.m22) * half.z;
            return new AABB(pos.x - ex, pos.y - ey, pos.z - ez, pos.x + ex, pos.y + ey, pos.z + ez);
        }
    }
}
