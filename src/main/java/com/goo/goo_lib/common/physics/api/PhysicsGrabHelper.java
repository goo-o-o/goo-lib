package com.goo.goo_lib.common.physics.api;

import com.goo.goo_lib.common.event.custom.physics.PhysicsGrabEvent;
import com.goo.goo_lib.common.physics.PhysicsWorld;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reusable raycast grab-and-throw helper for players and downstream mods.
 */
public final class PhysicsGrabHelper {
    private final Map<UUID, GrabState> activeGrabs = new ConcurrentHashMap<>();

    public record GrabState(int bodyId, double distance) {
    }

    @Nullable
    public PhysicsBody toggleGrab(Player player, PhysicsWorld world, double maxRange) {
        if (isGrabbing(player)) {
            release(player, world, 0.0);
            return null;
        }
        return tryGrab(player, world, maxRange);
    }

    @Nullable
    public PhysicsBody tryGrab(Player player, PhysicsWorld world, double maxRange) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        PhysicsRaycastHit hit = world.raycast(eye, look, (float) maxRange);
        if (hit == null || hit.body() == null) {
            return null;
        }
        PhysicsBody body = hit.body();
        if (!body.getConfig().behavior().canBeGrabbed(player, body)) {
            return null;
        }
        double dist = Math.max(1.5, Math.min(maxRange, eye.distanceTo(hit.hitPosition())));
        PhysicsGrabEvent.Start event = new PhysicsGrabEvent.Start(player, world, body, dist);
        if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
            return null;
        }
        activeGrabs.put(player.getUUID(), new GrabState(body.getId(), Math.max(0.5, event.getHoldDistance())));
        body.activate();
        return body;
    }

    public void tickHold(Player player, PhysicsWorld world) {
        GrabState state = activeGrabs.get(player.getUUID());
        if (state == null) {
            return;
        }
        PhysicsBody body = world.getBody(state.bodyId());
        if (body == null || body.isRemoved()) {
            activeGrabs.remove(player.getUUID());
            return;
        }
        body.activate();
        Vec3 target = player.getEyePosition().add(player.getLookAngle().scale(state.distance()));
        Vec3 diff = target.subtract(body.getPosition());
        Vec3 desiredVel = diff.scale(14.0);
        double speed = desiredVel.length();
        if (speed > 16.0) {
            desiredVel = desiredVel.scale(16.0 / speed);
        }
        body.setLinearVelocity(desiredVel);
        body.setAngularVelocity(body.getAngularVelocity().scale(0.75));
    }

    public boolean release(Player player, PhysicsWorld world, double throwImpulse) {
        GrabState state = activeGrabs.get(player.getUUID());
        if (state == null) {
            return false;
        }
        PhysicsBody body = world.getBody(state.bodyId());
        if (body != null && !body.isRemoved()) {
            PhysicsGrabEvent.Release event = new PhysicsGrabEvent.Release(player, world, body, throwImpulse);
            if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
                return false;
            }
            activeGrabs.remove(player.getUUID());
            double finalImpulse = event.getThrowImpulse();
            if (finalImpulse > 0.0) {
                body.activate();
                body.applyImpulse(player.getLookAngle().scale(finalImpulse * body.getConfig().mass()));
            }
        } else {
            activeGrabs.remove(player.getUUID());
        }
        return true;
    }

    public void releaseForPlayer(UUID playerUuid) {
        activeGrabs.remove(playerUuid);
    }

    public boolean isGrabbing(Player player) {
        return activeGrabs.containsKey(player.getUUID());
    }
}
