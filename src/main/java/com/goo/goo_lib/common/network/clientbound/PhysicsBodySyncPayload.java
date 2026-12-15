package com.goo.goo_lib.common.network.clientbound;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.physics.api.PhysicsShape;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/**
 * Batched awake-body transform sync packet sent to clients.
 */
public record PhysicsBodySyncPayload(List<Entry> entries) implements CustomPacketPayload {
    public static final Type<PhysicsBodySyncPayload> TYPE = new Type<>(GooLib.loc("physics_body_sync"));

    public record Entry(
            int bodyId,
            Vec3 position,
            Quaternionf rotation,
            boolean awake
    ) {
    }

    public static final StreamCodec<FriendlyByteBuf, PhysicsBodySyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.entries.size());
                for (Entry e : payload.entries) {
                    buf.writeVarInt(e.bodyId);
                    buf.writeDouble(e.position.x);
                    buf.writeDouble(e.position.y);
                    buf.writeDouble(e.position.z);
                    PhysicsShape.QUAT_STREAM.encode(buf, e.rotation);
                    buf.writeBoolean(e.awake);
                }
            },
            buf -> {
                int count = buf.readVarInt();
                List<Entry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    int id = buf.readVarInt();
                    Vec3 pos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
                    Quaternionf rot = PhysicsShape.QUAT_STREAM.decode(buf);
                    boolean awake = buf.readBoolean();
                    entries.add(new Entry(id, pos, rot, awake));
                }
                return new PhysicsBodySyncPayload(entries);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
