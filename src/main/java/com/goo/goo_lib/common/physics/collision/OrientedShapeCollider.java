package com.goo.goo_lib.common.physics.collision;

import com.goo.goo_lib.common.physics.api.PhysicsShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Exact oriented and curved shape collision solver + raycaster between axis-aligned
 * Minecraft entity bounding boxes and oriented Jolt {@link PhysicsShape} primitives.
 * <p>
 * Safe to call on both server and client threads (zero client-only imports).
 */
public final class OrientedShapeCollider {
    private OrientedShapeCollider() {
    }

    /**
     * Computes the minimum translation vector (MTV) to push {@code entityBox} out of {@code shape}
     * located at {@code bodyPos} with orientation {@code bodyRot}.
     *
     * @return world-space push vector, or {@code null} if there is no intersection.
     */
    @Nullable
    public static Vec3 resolve(AABB entityBox, Vec3 bodyPos, Quaternionf bodyRot, PhysicsShape shape) {
        return switch (shape) {
            case PhysicsShape.Box box -> resolveObb(entityBox, bodyPos, bodyRot, box.halfExtents());
            case PhysicsShape.Sphere sphere -> resolveSphere(entityBox, bodyPos, sphere.radius());
            case PhysicsShape.Capsule capsule -> resolveCapsule(entityBox, bodyPos, bodyRot, capsule.halfHeight(), capsule.radius());
            case PhysicsShape.Cylinder cyl -> resolveCylinder(entityBox, bodyPos, bodyRot, cyl.halfHeight(), cyl.radius());
            case PhysicsShape.ConvexHull hull -> resolveObb(entityBox, bodyPos, bodyRot, hull.approximateHalfExtents());
            case PhysicsShape.Compound comp -> {
                Vec3 deepest = null;
                double maxLenSq = 0.0;
                for (PhysicsShape.SubShape sub : comp.children()) {
                    Vector3f rotatedOffset = new Vector3f(sub.offset());
                    bodyRot.transform(rotatedOffset);
                    Vec3 subPos = bodyPos.add(rotatedOffset.x, rotatedOffset.y, rotatedOffset.z);
                    Quaternionf subRot = new Quaternionf(bodyRot).mul(sub.rotation());
                    Vec3 mtv = resolve(entityBox, subPos, subRot, sub.shape());
                    if (mtv != null) {
                        double lenSq = mtv.lengthSqr();
                        if (lenSq > maxLenSq) {
                            maxLenSq = lenSq;
                            deepest = mtv;
                        }
                    }
                }
                yield deepest;
            }
        };
    }

    /**
     * Exact 3D Separating Axis Theorem (15 axes) between an axis-aligned {@code entityBox}
     * and an oriented bounding box (OBB).
     */
    @Nullable
    private static Vec3 resolveObb(AABB entityBox, Vec3 obbCenter, Quaternionf obbRot, Vector3f obbHalf) {
        Vector3f aCenter = new Vector3f(
                (float) ((entityBox.minX + entityBox.maxX) * 0.5),
                (float) ((entityBox.minY + entityBox.maxY) * 0.5),
                (float) ((entityBox.minZ + entityBox.maxZ) * 0.5)
        );
        Vector3f aHalf = new Vector3f(
                (float) (entityBox.getXsize() * 0.5),
                (float) (entityBox.getYsize() * 0.5),
                (float) (entityBox.getZsize() * 0.5)
        );
        Vector3f bCenter = new Vector3f((float) obbCenter.x, (float) obbCenter.y, (float) obbCenter.z);
        Vector3f t = new Vector3f(aCenter).sub(bCenter); // vector from B to A

        Matrix3f rotMat = new Matrix3f().rotation(obbRot);
        Vector3f[] bAxes = {
                new Vector3f(rotMat.m00, rotMat.m01, rotMat.m02),
                new Vector3f(rotMat.m10, rotMat.m11, rotMat.m12),
                new Vector3f(rotMat.m20, rotMat.m21, rotMat.m22)
        };
        Vector3f[] aAxes = {
                new Vector3f(1, 0, 0),
                new Vector3f(0, 1, 0),
                new Vector3f(0, 0, 1)
        };

        float minOverlap = Float.MAX_VALUE;
        Vector3f bestAxis = null;

        // Test 3 world axes (A) + 3 OBB axes (B) + 9 cross products
        for (int i = 0; i < 3; i++) {
            float overlap = testSatAxis(aAxes[i], t, aAxes, aHalf, bAxes, obbHalf);
            if (overlap <= 0f) return null;
            if (overlap < minOverlap) {
                minOverlap = overlap;
                bestAxis = new Vector3f(aAxes[i]);
            }
        }
        for (int i = 0; i < 3; i++) {
            float overlap = testSatAxis(bAxes[i], t, aAxes, aHalf, bAxes, obbHalf);
            if (overlap <= 0f) return null;
            if (overlap < minOverlap) {
                minOverlap = overlap;
                bestAxis = new Vector3f(bAxes[i]);
            }
        }
        Vector3f cross = new Vector3f();
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                aAxes[i].cross(bAxes[j], cross);
                float lenSq = cross.lengthSquared();
                if (lenSq < 1e-6f) continue;
                cross.mul(1.0f / (float) Math.sqrt(lenSq));
                float overlap = testSatAxis(cross, t, aAxes, aHalf, bAxes, obbHalf);
                if (overlap <= 0f) return null;
                if (overlap < minOverlap) {
                    minOverlap = overlap;
                    bestAxis = new Vector3f(cross);
                }
            }
        }

        if (bestAxis == null) return null;
        if (bestAxis.dot(t) < 0f) {
            bestAxis.negate();
        }
        return new Vec3(bestAxis.x * minOverlap, bestAxis.y * minOverlap, bestAxis.z * minOverlap);
    }

    private static float testSatAxis(
            Vector3f axis, Vector3f t,
            Vector3f[] aAxes, Vector3f aHalf,
            Vector3f[] bAxes, Vector3f bHalf
    ) {
        float ra = aHalf.x * Math.abs(axis.dot(aAxes[0]))
                + aHalf.y * Math.abs(axis.dot(aAxes[1]))
                + aHalf.z * Math.abs(axis.dot(aAxes[2]));
        float rb = bHalf.x * Math.abs(axis.dot(bAxes[0]))
                + bHalf.y * Math.abs(axis.dot(bAxes[1]))
                + bHalf.z * Math.abs(axis.dot(bAxes[2]));
        float dist = Math.abs(t.dot(axis));
        return (ra + rb) - dist;
    }

    @Nullable
    private static Vec3 resolveSphere(AABB entityBox, Vec3 center, float radius) {
        double cx = Math.max(entityBox.minX, Math.min(center.x, entityBox.maxX));
        double cy = Math.max(entityBox.minY, Math.min(center.y, entityBox.maxY));
        double cz = Math.max(entityBox.minZ, Math.min(center.z, entityBox.maxZ));

        double dx = cx - center.x;
        double dy = cy - center.y;
        double dz = cz - center.z;
        double distSq = dx * dx + dy * dy + dz * dz;

        if (distSq >= (double) radius * radius) {
            return null;
        }
        if (distSq > 1e-8) {
            double dist = Math.sqrt(distSq);
            double pen = radius - dist;
            return new Vec3((dx / dist) * pen, (dy / dist) * pen, (dz / dist) * pen);
        }
        // Center is inside entityBox: push out along shortest axis
        double px = Math.min(entityBox.maxX - center.x, center.x - entityBox.minX);
        double py = Math.min(entityBox.maxY - center.y, center.y - entityBox.minY);
        double pz = Math.min(entityBox.maxZ - center.z, center.z - entityBox.minZ);
        if (py <= px && py <= pz) {
            double sign = (entityBox.minY + entityBox.maxY) * 0.5 >= center.y ? 1.0 : -1.0;
            return new Vec3(0.0, sign * (py + radius), 0.0);
        }
        if (px <= pz) {
            double sign = (entityBox.minX + entityBox.maxX) * 0.5 >= center.x ? 1.0 : -1.0;
            return new Vec3(sign * (px + radius), 0.0, 0.0);
        }
        double sign = (entityBox.minZ + entityBox.maxZ) * 0.5 >= center.z ? 1.0 : -1.0;
        return new Vec3(0.0, 0.0, sign * (pz + radius));
    }

    @Nullable
    private static Vec3 resolveCapsule(AABB entityBox, Vec3 center, Quaternionf rot, float halfHeight, float radius) {
        Vector3f up = new Vector3f(0f, halfHeight, 0f);
        rot.transform(up);
        Vec3 a = center.subtract(up.x, up.y, up.z);
        Vec3 b = center.add(up.x, up.y, up.z);
        Vec3 ab = b.subtract(a);
        double abLenSq = ab.lengthSqr();

        // Iterative closest-point projection between segment A..B and entityBox
        Vec3 pSeg = center;
        if (abLenSq > 1e-8) {
            for (int iter = 0; iter < 4; iter++) {
                double qx = Math.max(entityBox.minX, Math.min(pSeg.x, entityBox.maxX));
                double qy = Math.max(entityBox.minY, Math.min(pSeg.y, entityBox.maxY));
                double qz = Math.max(entityBox.minZ, Math.min(pSeg.z, entityBox.maxZ));
                double t = ((qx - a.x) * ab.x + (qy - a.y) * ab.y + (qz - a.z) * ab.z) / abLenSq;
                t = Math.max(0.0, Math.min(1.0, t));
                pSeg = a.add(ab.scale(t));
            }
        }
        return resolveSphere(entityBox, pSeg, radius);
    }

    @Nullable
    private static Vec3 resolveCylinder(AABB entityBox, Vec3 center, Quaternionf rot, float halfHeight, float radius) {
        // Transform entityBox into cylinder local space by computing local AABB bounds
        Quaternionf invRot = new Quaternionf(rot).conjugate();
        Vector3f boxCenter = new Vector3f(
                (float) ((entityBox.minX + entityBox.maxX) * 0.5 - center.x),
                (float) ((entityBox.minY + entityBox.maxY) * 0.5 - center.y),
                (float) ((entityBox.minZ + entityBox.maxZ) * 0.5 - center.z)
        );
        invRot.transform(boxCenter);

        Vector3f boxHalf = new Vector3f(
                (float) (entityBox.getXsize() * 0.5),
                (float) (entityBox.getYsize() * 0.5),
                (float) (entityBox.getZsize() * 0.5)
        );
        Matrix3f invMat = new Matrix3f().rotation(invRot);
        float lx = Math.abs(invMat.m00) * boxHalf.x + Math.abs(invMat.m10) * boxHalf.y + Math.abs(invMat.m20) * boxHalf.z;
        float ly = Math.abs(invMat.m01) * boxHalf.x + Math.abs(invMat.m11) * boxHalf.y + Math.abs(invMat.m21) * boxHalf.z;
        float lz = Math.abs(invMat.m02) * boxHalf.x + Math.abs(invMat.m12) * boxHalf.y + Math.abs(invMat.m22) * boxHalf.z;

        float overlapY = (halfHeight + ly) - Math.abs(boxCenter.y);
        if (overlapY <= 0f) return null;

        float minX = boxCenter.x - lx, maxX = boxCenter.x + lx;
        float minZ = boxCenter.z - lz, maxZ = boxCenter.z + lz;
        float cx = Math.max(minX, Math.min(0f, maxX));
        float cz = Math.max(minZ, Math.min(0f, maxZ));
        float distSqXZ = cx * cx + cz * cz;
        if (distSqXZ >= radius * radius) return null;

        Vector3f localMtv;
        if (distSqXZ > 1e-6f) {
            float distXZ = (float) Math.sqrt(distSqXZ);
            float overlapXZ = radius - distXZ;
            if (overlapY <= overlapXZ) {
                localMtv = new Vector3f(0f, boxCenter.y >= 0f ? overlapY : -overlapY, 0f);
            } else {
                localMtv = new Vector3f((cx / distXZ) * overlapXZ, 0f, (cz / distXZ) * overlapXZ);
            }
        } else {
            // Cylinder axis passes through local box
            float penX = Math.min(maxX, -minX) + radius;
            float penZ = Math.min(maxZ, -minZ) + radius;
            float overlapXZ = Math.min(penX, penZ);
            if (overlapY <= overlapXZ) {
                localMtv = new Vector3f(0f, boxCenter.y >= 0f ? overlapY : -overlapY, 0f);
            } else if (penX <= penZ) {
                localMtv = new Vector3f(boxCenter.x >= 0f ? penX : -penX, 0f, 0f);
            } else {
                localMtv = new Vector3f(0f, 0f, boxCenter.z >= 0f ? penZ : -penZ);
            }
        }

        rot.transform(localMtv);
        return new Vec3(localMtv.x, localMtv.y, localMtv.z);
    }

    /**
     * Exact local-space ray intersection against {@code shape}.
     *
     * @return distance along {@code localDir} (assumed unit length), or {@code -1.0} if missed.
     */
    public static double raycastShape(Vector3f localOrigin, Vector3f localDir, PhysicsShape shape) {
        return switch (shape) {
            case PhysicsShape.Box box -> intersectRayBox(localOrigin, localDir, box.halfExtents());
            case PhysicsShape.Sphere sphere -> intersectRaySphere(localOrigin, localDir, sphere.radius());
            case PhysicsShape.Capsule capsule -> intersectRayCapsule(localOrigin, localDir, capsule.halfHeight(), capsule.radius());
            case PhysicsShape.Cylinder cyl -> intersectRayCylinder(localOrigin, localDir, cyl.halfHeight(), cyl.radius());
            case PhysicsShape.ConvexHull hull -> intersectRayBox(localOrigin, localDir, hull.approximateHalfExtents());
            case PhysicsShape.Compound comp -> {
                double best = -1.0;
                for (PhysicsShape.SubShape sub : comp.children()) {
                    Quaternionf inv = new Quaternionf(sub.rotation()).conjugate();
                    Vector3f subO = new Vector3f(localOrigin).sub(sub.offset());
                    Vector3f subD = new Vector3f(localDir);
                    inv.transform(subO);
                    inv.transform(subD);
                    double t = raycastShape(subO, subD, sub.shape());
                    if (t >= 0.0 && (best < 0.0 || t < best)) {
                        best = t;
                    }
                }
                yield best;
            }
        };
    }

    private static double intersectRayBox(Vector3f o, Vector3f d, Vector3f h) {
        double tMin = 0.0;
        double tMax = Double.MAX_VALUE;
        for (int axis = 0; axis < 3; axis++) {
            double origin = o.get(axis);
            double dir = d.get(axis);
            double minB = -h.get(axis);
            double maxB = h.get(axis);
            if (Math.abs(dir) < 1e-7) {
                if (origin < minB || origin > maxB) return -1.0;
            } else {
                double invD = 1.0 / dir;
                double t1 = (minB - origin) * invD;
                double t2 = (maxB - origin) * invD;
                if (t1 > t2) {
                    double tmp = t1;
                    t1 = t2;
                    t2 = tmp;
                }
                tMin = Math.max(tMin, t1);
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) return -1.0;
            }
        }
        return tMin;
    }

    private static double intersectRaySphere(Vector3f o, Vector3f d, float radius) {
        double b = o.x * d.x + o.y * d.y + o.z * d.z;
        double c = o.x * o.x + o.y * o.y + o.z * o.z - (double) radius * radius;
        if (c <= 0.0) return 0.0;
        double disc = b * b - c;
        if (disc < 0.0) return -1.0;
        double t = -b - Math.sqrt(disc);
        return t >= 0.0 ? t : -1.0;
    }

    private static double intersectRayCapsule(Vector3f o, Vector3f d, float hh, float radius) {
        double best = -1.0;
        // Infinite cylinder around Y clipped to [-hh, +hh]
        double a = d.x * d.x + d.z * d.z;
        if (a > 1e-8) {
            double b = o.x * d.x + o.z * d.z;
            double c = o.x * o.x + o.z * o.z - (double) radius * radius;
            double disc = b * b - a * c;
            if (disc >= 0.0) {
                double t = (-b - Math.sqrt(disc)) / a;
                if (t >= 0.0) {
                    double y = o.y + t * d.y;
                    if (y >= -hh && y <= hh) {
                        best = t;
                    }
                }
            }
        }
        // Top and bottom hemisphere caps
        double tTop = intersectRaySphere(new Vector3f(o.x, o.y - hh, o.z), d, radius);
        if (tTop >= 0.0 && (best < 0.0 || tTop < best)) best = tTop;
        double tBot = intersectRaySphere(new Vector3f(o.x, o.y + hh, o.z), d, radius);
        if (tBot >= 0.0 && (best < 0.0 || tBot < best)) best = tBot;
        return best;
    }

    private static double intersectRayCylinder(Vector3f o, Vector3f d, float hh, float radius) {
        double best = -1.0;
        double a = d.x * d.x + d.z * d.z;
        if (a > 1e-8) {
            double b = o.x * d.x + o.z * d.z;
            double c = o.x * o.x + o.z * o.z - (double) radius * radius;
            double disc = b * b - a * c;
            if (disc >= 0.0) {
                double t = (-b - Math.sqrt(disc)) / a;
                if (t >= 0.0) {
                    double y = o.y + t * d.y;
                    if (y >= -hh && y <= hh) {
                        best = t;
                    }
                }
            }
        }
        if (Math.abs(d.y) > 1e-7) {
            for (float capY : new float[]{hh, -hh}) {
                double t = (capY - o.y) / d.y;
                if (t >= 0.0) {
                    double hx = o.x + t * d.x;
                    double hz = o.z + t * d.z;
                    if (hx * hx + hz * hz <= (double) radius * radius) {
                        if (best < 0.0 || t < best) best = t;
                    }
                }
            }
        }
        return best;
    }
}
