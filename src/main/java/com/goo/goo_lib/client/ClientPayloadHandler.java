package com.goo.goo_lib.client;

import com.goo.goo_lib.client.physics.ClientPhysicsMirror;
import com.goo.goo_lib.client.physics.PhysicsDebugRenderer;
import com.goo.goo_lib.common.network.clientbound.DisplayItemActivationPayload;
import com.goo.goo_lib.common.network.clientbound.ImpactFramePayload;
import com.goo.goo_lib.common.network.clientbound.LightningPayload;
import com.goo.goo_lib.common.network.clientbound.PhysicsBodyDespawnPayload;
import com.goo.goo_lib.common.network.clientbound.PhysicsBodySpawnPayload;
import com.goo.goo_lib.common.network.clientbound.PhysicsBodySyncPayload;
import com.goo.goo_lib.common.network.clientbound.PhysicsDebugTogglePayload;
import com.goo.goo_lib.common.network.clientbound.ResetEnvironmentColorPayload;
import com.goo.goo_lib.common.network.clientbound.ScreenShakePayload;
import com.goo.goo_lib.common.network.clientbound.SetEnvironmentColorPayload;
import com.goo.goo_lib.util.color.EnvironmentColorType;
import com.goo.goo_lib.util.color.EnvironmentColorUtil;
import com.goo.goo_lib.util.impactframe.ImpactFrameInstance;
import com.goo.goo_lib.util.impactframe.ImpactFrameUtil;
import com.goo.goo_lib.util.lightning.LightningUtil;
import com.goo.goo_lib.util.screenshake.ScreenShakeUtil;
import com.goo.goo_lib.util.screenshake.ShakeInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public class ClientPayloadHandler {
    public static void handle(final DisplayItemActivationPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.gameRenderer.displayItemActivation(payload.stack());
        });
    }

    public static void handle(final ResetEnvironmentColorPayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            context.enqueueWork(() -> {
                for (EnvironmentColorType type : packet.environmentColorTypes()) {
                    EnvironmentColorUtil.resetColor(packet.identifier(), type);
                }
            });
        }
    }

    public static void handle(final ScreenShakePayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            ShakeInstance instance = ShakeInstance.builder()
                    .identifier(packet.identifier())
                    .speed(packet.speed())
                    .durationTicks(packet.durationTicks())
                    .fadeInTicks(packet.fadeInTicks())
                    .fadeOutTicks(packet.fadeOutTicks())
                    .fadeInCurve(packet.fadeInCurve())
                    .fadeOutCurve(packet.fadeOutCurve())
                    .motionBlur(packet.motionBlur())
                    .maxX(packet.maxX())
                    .maxY(packet.maxY())
                    .maxPitch(packet.maxPitch())
                    .maxYaw(packet.maxYaw())
                    .maxRoll(packet.maxRoll())
                    .sourcePos(packet.sourcePos() != null ? new Vec3(packet.sourcePos()) : null)
                    .radius(packet.radius())
                    .build();
            ScreenShakeUtil.addShake(instance);
        }
    }

    public static void handle(final SetEnvironmentColorPayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            context.enqueueWork(() -> EnvironmentColorUtil.setColorOverride(packet.identifier(), packet.environmentColorType(), packet.priority(), packet.color()));
        }
    }

    public static void handle(final ImpactFramePayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            context.enqueueWork(() -> {
                ImpactFrameInstance instance = ImpactFrameInstance.builder()
                        .durationTicks(packet.durationTicks())
                        .freezeTicks(packet.freezeTicks())
                        .style(packet.style())
                        .threshold(packet.threshold())
                        .edgeStrength(packet.edgeStrength())
                        .starEnabled(packet.starEnabled())
                        .starScale(packet.starScale())
                        .speedLinesIntensity(packet.speedLinesIntensity())
                        .radialZoom(packet.radialZoom())
                        .darkColor(packet.darkColor())
                        .lightColor(packet.lightColor())
                        .cameraRoll(packet.cameraRoll())
                        .fovPunch(packet.fovPunch())
                        .screenShakeIntensity(packet.screenShakeIntensity())
                        .sourcePos(packet.sourcePos() != null ? new Vec3(packet.sourcePos()) : null)
                        .radius(packet.radius())
                        .build();
                ImpactFrameUtil.trigger(instance);
            });
        }
    }

    public static void handle(final LightningPayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            context.enqueueWork(() -> {
                switch (packet.action()) {
                    case POINT_TO_POINT -> {
                        if (packet.points().size() >= 2 && packet.config() != null) {
                            LightningUtil.spawnPointToPoint(packet.points().get(0), packet.points().get(1), packet.config());
                        }
                    }
                    case CHAIN_POINTS -> {
                        if (packet.points().size() >= 2 && packet.config() != null) {
                            LightningUtil.spawnChain(packet.points(), packet.config());
                        }
                    }
                    case CHAIN_ENTITIES -> {
                        if (packet.entityIds().length >= 2 && packet.config() != null) {
                            LightningUtil.spawnEntityChain(packet.entityIds(), packet.config());
                        }
                    }
                    case BURST_ENTITY -> {
                        if (packet.config() != null) {
                            LightningUtil.spawnBurst(packet.burstEntityId(), packet.config());
                        }
                    }
                    case BURST_POINT -> {
                        if (!packet.points().isEmpty() && packet.config() != null) {
                            LightningUtil.spawnBurst(packet.points().getFirst(), packet.config());
                        }
                    }
                    case AREA -> {
                        if (!packet.points().isEmpty() && packet.config() != null) {
                            LightningUtil.spawnArea(packet.points().getFirst(), packet.areaRadius(), packet.config());
                        }
                    }
                }
            });
        }
    }

    public static void handle(final PhysicsBodySpawnPayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            context.enqueueWork(() -> ClientPhysicsMirror.handleSpawn(packet.entries()));
        }
    }

    public static void handle(final PhysicsBodyDespawnPayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            context.enqueueWork(() -> ClientPhysicsMirror.handleDespawn(packet.bodyIds()));
        }
    }

    public static void handle(final PhysicsBodySyncPayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            context.enqueueWork(() -> ClientPhysicsMirror.handleSync(packet.entries()));
        }
    }

    public static void handle(final PhysicsDebugTogglePayload packet, final IPayloadContext context) {
        if (context.flow().isClientbound()) {
            context.enqueueWork(() -> PhysicsDebugRenderer.setEnabled(packet.enabled()));
        }
    }
}
