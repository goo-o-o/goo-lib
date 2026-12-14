package com.goo.goo_lib.common.network.clientbound;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.util.impactframe.ImpactFrameInstance;
import com.goo.goo_lib.util.impactframe.ImpactFrameStyle;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Objects;

public record ImpactFramePayload(
        int durationTicks,
        int freezeTicks,
        ImpactFrameStyle style,
        float threshold,
        float edgeStrength,
        boolean starEnabled,
        float starScale,
        float speedLinesIntensity,
        float radialZoom,
        int darkColor,
        int lightColor,
        float cameraRoll,
        float fovPunch,
        float screenShakeIntensity,
        @Nullable Vector3f sourcePos,
        double radius
) implements CustomPacketPayload {

    public ImpactFramePayload(ImpactFrameInstance instance) {
        this(
                instance.getDurationTicks(),
                instance.getFreezeTicks(),
                instance.getStyle(),
                instance.getThreshold(),
                instance.getEdgeStrength(),
                instance.isStarEnabled(),
                instance.getStarScale(),
                instance.getSpeedLinesIntensity(),
                instance.getRadialZoom(),
                instance.getDarkColor(),
                instance.getLightColor(),
                instance.getCameraRoll(),
                instance.getFovPunch(),
                instance.getScreenShakeIntensity(),
                instance.getSourcePos() != null ? instance.getSourcePos().toVector3f() : null,
                instance.getRadius()
        );
    }

    public static void sendTo(ServerPlayer player, ImpactFrameInstance instance) {
        PacketDistributor.sendToPlayer(player, new ImpactFramePayload(instance));
    }

    public static void sendToNear(ServerLevel level, Vec3 pos, double radius, ImpactFrameInstance instance) {
        PacketDistributor.sendToPlayersNear(level, null, pos.x, pos.y, pos.z, radius, new ImpactFramePayload(instance));
    }

    public static final Type<ImpactFramePayload> TYPE = new Type<>(GooLib.loc("impact_frame"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ImpactFramePayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.durationTicks);
                buf.writeVarInt(payload.freezeTicks);
                buf.writeEnum(payload.style);
                buf.writeFloat(payload.threshold);
                buf.writeFloat(payload.edgeStrength);
                buf.writeBoolean(payload.starEnabled);
                buf.writeFloat(payload.starScale);
                buf.writeFloat(payload.speedLinesIntensity);
                buf.writeFloat(payload.radialZoom);
                buf.writeInt(payload.darkColor);
                buf.writeInt(payload.lightColor);
                buf.writeFloat(payload.cameraRoll);
                buf.writeFloat(payload.fovPunch);
                buf.writeFloat(payload.screenShakeIntensity);
                buf.writeNullable(payload.sourcePos(), (buffer, pos) -> buffer.writeVector3f(Objects.requireNonNull(pos)));
                buf.writeDouble(payload.radius);
            },
            buf -> new ImpactFramePayload(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readEnum(ImpactFrameStyle.class),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readBoolean(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readNullable(RegistryFriendlyByteBuf::readVector3f),
                    buf.readDouble()
            )
    );

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
