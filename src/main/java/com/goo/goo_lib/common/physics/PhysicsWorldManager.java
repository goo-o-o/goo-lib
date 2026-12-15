package com.goo.goo_lib.common.physics;

import com.goo.goo_lib.common.CommonConfig;
import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.network.serverbound.PhysicsGrabActionPayload;
import com.goo.goo_lib.common.physics.api.PhysicsBody;
import com.goo.goo_lib.common.physics.api.PhysicsGrabHelper;
import com.goo.goo_lib.common.physics.api.PhysicsRaycastHit;
import com.goo.goo_lib.common.physics.native_.JoltNativeLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the lifecycle of per-{@link ServerLevel} {@link PhysicsWorld} instances.
 */
@EventBusSubscriber(modid = GooLib.MOD_ID)
public final class PhysicsWorldManager {
    private static final Map<ResourceKey<Level>, PhysicsWorld> WORLDS = new ConcurrentHashMap<>();
    private static final PhysicsGrabHelper GRAB_HELPER = new PhysicsGrabHelper();
    private static final double GRAB_RANGE = 6.0;
    private static final double THROW_IMPULSE = 14.0;

    private PhysicsWorldManager() {
    }

    @Nullable
    public static PhysicsWorld get(Level level) {
        if (level == null || level.isClientSide()) {
            return null;
        }
        return WORLDS.get(level.dimension());
    }

    /**
     * Emergency recovery: tears down the current {@link PhysicsWorld} for {@code level},
     * despawns all bodies on clients, and starts a fresh {@link PhysicsThread}.
     */
    public static void resetWorld(ServerLevel level) {
        PhysicsWorld old = WORLDS.remove(level.dimension());
        if (old != null) {
            for (ServerPlayer player : level.players()) {
                GRAB_HELPER.releaseForPlayer(player.getUUID());
            }
            old.despawnAllOnClients();
            old.close();
        }
        if (CommonConfig.PHYSICS_ENABLED.get() && JoltNativeLoader.ensureLoaded()) {
            PhysicsWorld fresh = new PhysicsWorld(level);
            fresh.loadPersistentBodies();
            WORLDS.put(level.dimension(), fresh);
            for (ServerPlayer player : level.players()) {
                fresh.syncAllToPlayer(player);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!CommonConfig.PHYSICS_ENABLED.get() || !JoltNativeLoader.ensureLoaded()) {
            return;
        }
        WORLDS.computeIfAbsent(serverLevel.dimension(), key -> {
            PhysicsWorld world = new PhysicsWorld(serverLevel);
            world.loadPersistentBodies();
            return world;
        });
    }

    @SubscribeEvent
    public static void onLevelSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            PhysicsWorld world = WORLDS.get(serverLevel.dimension());
            if (world != null) {
                world.savePersistentBodies();
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            PhysicsWorld world = WORLDS.remove(serverLevel.dimension());
            if (world != null) {
                world.savePersistentBodies();
                world.close();
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (PhysicsWorld world : WORLDS.values()) {
            for (ServerPlayer player : world.getLevel().players()) {
                if (GRAB_HELPER.isGrabbing(player)) {
                    GRAB_HELPER.tickHold(player, world);
                }
            }
            world.onServerTick();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        for (PhysicsWorld world : WORLDS.values()) {
            world.close();
        }
        WORLDS.clear();
    }

    public static void handleGrabAction(ServerPlayer player, PhysicsGrabActionPayload.Action action) {
        PhysicsWorld world = get(player.level());
        if (world == null) {
            return;
        }
        switch (action) {
            case TOGGLE_GRAB -> {
                if (!player.getMainHandItem().isEmpty()) return;
                if (GRAB_HELPER.isGrabbing(player)) {
                    GRAB_HELPER.release(player, world, 0.0);
                    player.displayClientMessage(Component.literal("Dropped physics body"), true);
                } else {
                    PhysicsBody grabbed = GRAB_HELPER.tryGrab(player, world, GRAB_RANGE);
                    if (grabbed != null) {
                        player.displayClientMessage(Component.literal("Grabbed " + grabbed.getConfig().shape().typeId() + " (left-click to throw)"), true);
                    }
                }
            }
            case THROW -> {
                if (GRAB_HELPER.isGrabbing(player)) {
                    if (GRAB_HELPER.release(player, world, THROW_IMPULSE)) {
                        player.displayClientMessage(Component.literal("Threw physics body"), true);
                    }
                } else {
                    performPunch(player, world, null);
                }
            }
            case PUNCH -> performPunch(player, world, null);
        }
    }

    private static boolean performPunch(ServerPlayer player, PhysicsWorld world, @org.jetbrains.annotations.Nullable Vec3 blockHitPos) {
        double reach = player.blockInteractionRange();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        PhysicsRaycastHit hit = world.raycast(eye, look, (float) reach);
        if (hit == null || hit.body() == null) {
            return false;
        }
        if (blockHitPos != null) {
            double blockDist = eye.distanceTo(blockHitPos);
            double bodyDist = hit.fraction() * reach;
            if (bodyDist > blockDist + 0.15) {
                return false;
            }
        }
        PhysicsBody body = hit.body();
        Vec3 impulse = body.getConfig().behavior().computePunchImpulse(player, body, hit.hitPosition(), look);
        if (impulse.lengthSqr() > 1e-6) {
            body.activate();
            body.applyImpulseAtPoint(impulse, hit.hitPosition());
            body.getConfig().behavior().onPunched(player, body, hit.hitPosition(), impulse);
            Vec3 p = hit.hitPosition();
            world.getLevel().playSound(null, p.x, p.y, p.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.7f, 0.9f + world.getLevel().random.nextFloat() * 0.2f);
            return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.getMainHandItem().isEmpty()) {
            return;
        }
        PhysicsWorld world = get(player.level());
        if (world == null) return;

        if (GRAB_HELPER.isGrabbing(player)) {
            GRAB_HELPER.release(player, world, 0.0);
            player.displayClientMessage(Component.literal("Dropped physics body"), true);
            event.setCanceled(true);
            return;
        }

        PhysicsRaycastHit hit = world.raycast(player.getEyePosition(), player.getLookAngle(), (float) GRAB_RANGE);
        if (hit != null && hit.body() != null) {
            double blockDist = player.getEyePosition().distanceTo(event.getHitVec().getLocation());
            double bodyDist = hit.fraction() * GRAB_RANGE;
            if (bodyDist <= blockDist + 0.25) {
                PhysicsBody grabbed = GRAB_HELPER.tryGrab(player, world, GRAB_RANGE);
                if (grabbed != null) {
                    player.displayClientMessage(Component.literal("Grabbed " + grabbed.getConfig().shape().typeId() + " (left-click to throw)"), true);
                }
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PhysicsWorld world = get(player.level());
        if (world == null) return;

        if (player.getMainHandItem().isEmpty() && GRAB_HELPER.isGrabbing(player)) {
            if (GRAB_HELPER.release(player, world, THROW_IMPULSE)) {
                player.displayClientMessage(Component.literal("Threw physics body"), true);
                event.setCanceled(true);
            }
            return;
        }
        if (performPunch(player, world, Vec3.atCenterOf(event.getPos()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (event.getLevel().isClientSide() || !CommonConfig.ENABLE_EXPLOSION_INTERACTION.get()) {
            return;
        }
        PhysicsWorld world = get(event.getLevel());
        if (world == null) return;
        float radius = event.getExplosion().radius();
        world.applyExplosion(event.getExplosion().center(), radius, radius * 8.0f, radius * 2.5f);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GRAB_HELPER.releaseForPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PhysicsWorld world = get(player.level());
            if (world != null) {
                world.syncAllToPlayer(player);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        GRAB_HELPER.releaseForPlayer(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer player) {
            PhysicsWorld world = get(player.level());
            if (world != null) {
                world.syncAllToPlayer(player);
            }
        }
    }
}
