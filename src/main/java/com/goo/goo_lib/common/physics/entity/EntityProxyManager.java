package com.goo.goo_lib.common.physics.entity;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.physics.PhysicsThread;
import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Applies physically believable, mass-limited push impulses when vanilla {@link Entity}
 * instances walk into dynamic {@link PhysicsBody} objects (instead of infinite-mass kinematic
 * proxies that crush bodies into walls/floors).
 */
public final class EntityProxyManager {
    private static final double QUERY_EXPAND = 0.2;
    private static final double MAX_PUSH_SPEED_PER_MASS = 6.0;

    private final Map<UUID, Vec3> prevEntityPositions = new HashMap<>();

    public EntityProxyManager(PhysicsThread physicsThread) {
    }

    public void update(ServerLevel level, Collection<PhysicsBody> bodies) {
        if (!CommonConfig.ENABLE_ENTITY_COLLISION.get()) {
            prevEntityPositions.clear();
            return;
        }

        Set<UUID> seenEntities = new HashSet<>();
        Map<UUID, Vec3> entityVelocities = new HashMap<>();

        for (PhysicsBody body : bodies) {
            if (body.isRemoved() || body.getConfig().motionType() != MotionType.DYNAMIC) {
                continue;
            }
            AABB bodyBounds = body.getWorldBounds();
            AABB query = bodyBounds.inflate(QUERY_EXPAND);
            List<Entity> nearby = level.getEntities((Entity) null, query, e ->
                    e.isAlive() && !e.isSpectator() && !(e instanceof PhysicsEntity)
            );
            if (nearby.isEmpty()) continue;

            float bodyMass = Math.max(0.1f, body.getConfig().mass());
            Vec3 bodyPos = body.getPosition();
            Vec3 bodyVel = body.getLinearVelocity();

            for (Entity entity : nearby) {
                UUID uuid = entity.getUUID();
                Vec3 currPos = entity.position();
                seenEntities.add(uuid);

                Vec3 entityVel = entityVelocities.computeIfAbsent(uuid, id -> {
                    Vec3 prev = prevEntityPositions.get(id);
                    if (prev != null) {
                        return currPos.subtract(prev).scale(20.0);
                    }
                    return entity.getDeltaMovement().scale(20.0);
                });

                AABB eBox = entity.getBoundingBox();
                if (!eBox.inflate(0.08).intersects(bodyBounds)) {
                    continue;
                }

                // Standing on top: do not crush grounded bodies into the floor
                if (eBox.minY >= bodyBounds.maxY - 0.25) {
                    continue;
                }
                if (!body.getConfig().behavior().canBePushedByEntity(entity, body)) {
                    continue;
                }

                // Horizontal push normal from entity center to body center
                double dx = bodyPos.x - currPos.x;
                double dz = bodyPos.z - currPos.z;
                double horizDistSq = dx * dx + dz * dz;
                if (horizDistSq < 1e-6) {
                    continue;
                }
                double horizDist = Math.sqrt(horizDistSq);
                Vec3 normal = new Vec3(dx / horizDist, 0.0, dz / horizDist);

                double relSpeedAlongNormal = (entityVel.x - bodyVel.x) * normal.x + (entityVel.z - bodyVel.z) * normal.z;

                // Also add a gentle separation velocity if overlapping horizontally
                double overlapX = Math.min(eBox.maxX, bodyBounds.maxX) - Math.max(eBox.minX, bodyBounds.minX);
                double overlapZ = Math.min(eBox.maxZ, bodyBounds.maxZ) - Math.max(eBox.minZ, bodyBounds.minZ);
                double minOverlap = Math.max(0.0, Math.min(overlapX, overlapZ));
                double closingSpeed = Math.max(relSpeedAlongNormal, 0.0) + minOverlap * 4.0;

                if (closingSpeed <= 0.05) {
                    continue;
                }

                double entityMass = (entity instanceof Player)
                        ? 70.0
                        : Math.max(10.0, eBox.getXsize() * eBox.getYsize() * eBox.getZsize() * 60.0);
                double reducedMass = (entityMass * bodyMass) / (entityMass + bodyMass);
                double resist = Math.max(0.1, body.getConfig().behavior().getPushResistanceMultiplier(entity, body));
                double impulseMag = Math.min((closingSpeed * reducedMass * 0.65) / resist, bodyMass * MAX_PUSH_SPEED_PER_MASS);

                double contactY = Math.max(bodyBounds.minY, Math.min(bodyBounds.maxY, (eBox.minY + eBox.maxY) * 0.5));
                Vec3 contactPoint = new Vec3(bodyPos.x - normal.x * 0.1, contactY, bodyPos.z - normal.z * 0.1);

                body.activate();
                body.applyImpulseAtPoint(normal.scale(impulseMag), contactPoint);
            }
        }

        // Refresh position cache for next tick
        prevEntityPositions.keySet().retainAll(seenEntities);
        for (UUID id : seenEntities) {
            Entity e = level.getEntity(id);
            if (e != null) {
                prevEntityPositions.put(id, e.position());
            }
        }
    }
}
