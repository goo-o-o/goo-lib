package com.goo.goo_lib.common.network.clientbound;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.util.lightning.LightningConfig;
import com.goo.goo_lib.util.lightning.LightningFadeMode;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Clientbound payload for spawning point-to-point lightning, multi-hop chains,
 * one-shot entity/point bursts, and static areas.
 */
public record LightningPayload(
        Action action,
        List<Vec3> points,
        int[] entityIds,
        int burstEntityId,
        float areaRadius,
        @Nullable LightningConfig config
) implements CustomPacketPayload {

    public enum Action {
        POINT_TO_POINT,
        CHAIN_POINTS,
        CHAIN_ENTITIES,
        BURST_ENTITY,
        BURST_POINT,
        AREA
    }

    public static final Type<LightningPayload> TYPE = new Type<>(GooLib.loc("lightning"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LightningPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeEnum(payload.action);
                buf.writeVarInt(payload.points.size());
                for (Vec3 p : payload.points) {
                    buf.writeDouble(p.x);
                    buf.writeDouble(p.y);
                    buf.writeDouble(p.z);
                }
                buf.writeVarInt(payload.entityIds.length);
                for (int id : payload.entityIds) {
                    buf.writeVarInt(id);
                }
                buf.writeVarInt(payload.burstEntityId);
                buf.writeFloat(payload.areaRadius);
                buf.writeBoolean(payload.config != null);
                if (payload.config != null) {
                    writeConfig(buf, payload.config);
                }
            },
            buf -> {
                Action action = buf.readEnum(Action.class);
                int pointCount = buf.readVarInt();
                List<Vec3> points = new ArrayList<>(pointCount);
                for (int i = 0; i < pointCount; i++) {
                    points.add(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
                }
                int idCount = buf.readVarInt();
                int[] entityIds = new int[idCount];
                for (int i = 0; i < idCount; i++) {
                    entityIds[i] = buf.readVarInt();
                }
                int burstEntityId = buf.readVarInt();
                float areaRadius = buf.readFloat();
                LightningConfig config = buf.readBoolean() ? readConfig(buf) : null;
                return new LightningPayload(action, points, entityIds, burstEntityId, areaRadius, config);
            }
    );

    public static LightningPayload pointToPoint(Vec3 start, Vec3 end, LightningConfig config) {
        return new LightningPayload(Action.POINT_TO_POINT, List.of(start, end), new int[0], -1, 0.0F, config);
    }

    public static LightningPayload chainPoints(List<Vec3> points, LightningConfig config) {
        return new LightningPayload(Action.CHAIN_POINTS, List.copyOf(points), new int[0], -1, 0.0F, config);
    }

    public static LightningPayload chainEntities(int[] entityIds, LightningConfig config) {
        return new LightningPayload(Action.CHAIN_ENTITIES, List.of(), entityIds.clone(), -1, 0.0F, config);
    }

    public static LightningPayload burstEntity(int entityId, LightningConfig config) {
        return new LightningPayload(Action.BURST_ENTITY, List.of(), new int[0], entityId, config.getBurstRadius(), config);
    }

    public static LightningPayload burstPoint(Vec3 center, LightningConfig config) {
        return new LightningPayload(Action.BURST_POINT, List.of(center), new int[0], -1, config.getBurstRadius(), config);
    }

    public static LightningPayload area(Vec3 center, float radius, LightningConfig config) {
        return new LightningPayload(Action.AREA, List.of(center), new int[0], -1, radius, config);
    }

    public static void sendTo(ServerPlayer player, LightningPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static void sendToNear(ServerLevel level, Vec3 pos, double radius, LightningPayload payload) {
        PacketDistributor.sendToPlayersNear(level, null, pos.x, pos.y, pos.z, radius, payload);
    }

    private static void writeConfig(RegistryFriendlyByteBuf buf, LightningConfig c) {
        buf.writeInt(c.getCoreColor());
        buf.writeInt(c.getOuterColor());
        buf.writeFloat(c.getThickness());
        buf.writeFloat(c.getJaggedness());
        buf.writeVarInt(c.getSubdivisions());
        buf.writeVarInt(c.getSmoothingIterations());
        buf.writeFloat(c.getBranchChance());
        buf.writeVarInt(c.getMaxBranchDepth());
        buf.writeFloat(c.getBranchLengthScale());
        buf.writeFloat(c.getBranchThicknessScale());
        buf.writeFloat(c.getStartTaper());
        buf.writeFloat(c.getEndTaper());
        buf.writeVarInt(c.getDurationTicks());
        buf.writeEnum(c.getFadeMode());
        buf.writeVarInt(c.getFadeOutTicks());
        buf.writeVarInt(c.getTravelTicks());
        buf.writeVarInt(c.getHopDelayTicks());
        buf.writeVarInt(c.getRefreshTicks());
        buf.writeFloat(c.getLifetimeJitter());
        buf.writeFloat(c.getThicknessJitter());
        buf.writeVarInt(c.getBurstCount());
        buf.writeFloat(c.getBurstRadius());
        buf.writeFloat(c.getArcLength());
        buf.writeBoolean(c.isBloomEnabled());
        buf.writeFloat(c.getBloomIntensity());
        buf.writeFloat(c.getBloomSpread());
        buf.writeFloat(c.getEdgeSharpness());
        buf.writeFloat(c.getCoreRatio());
        buf.writeBoolean(c.isAdditive());
    }

    private static LightningConfig readConfig(RegistryFriendlyByteBuf buf) {
        return LightningConfig.builder()
                .coreColor(buf.readInt())
                .outerColor(buf.readInt())
                .thickness(buf.readFloat())
                .jaggedness(buf.readFloat())
                .subdivisions(buf.readVarInt())
                .smoothingIterations(buf.readVarInt())
                .branchChance(buf.readFloat())
                .maxBranchDepth(buf.readVarInt())
                .branchLengthScale(buf.readFloat())
                .branchThicknessScale(buf.readFloat())
                .startTaper(buf.readFloat())
                .endTaper(buf.readFloat())
                .durationTicks(buf.readVarInt())
                .fadeMode(buf.readEnum(LightningFadeMode.class))
                .fadeOutTicks(buf.readVarInt())
                .travelTicks(buf.readVarInt())
                .hopDelayTicks(buf.readVarInt())
                .refreshTicks(buf.readVarInt())
                .lifetimeJitter(buf.readFloat())
                .thicknessJitter(buf.readFloat())
                .burstCount(buf.readVarInt())
                .burstRadius(buf.readFloat())
                .arcLength(buf.readFloat())
                .bloomEnabled(buf.readBoolean())
                .bloomIntensity(buf.readFloat())
                .bloomSpread(buf.readFloat())
                .edgeSharpness(buf.readFloat())
                .coreRatio(buf.readFloat())
                .additive(buf.readBoolean())
                .build();
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
