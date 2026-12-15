package com.goo.goo_lib.common.network.clientbound;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsShape;
import com.goo.goo_lib.common.physics.ragdoll.RagdollVisual;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/**
 * Spawns or refreshes physics bodies on tracking clients.
 */
public record PhysicsBodySpawnPayload(List<Entry> entries) implements CustomPacketPayload {
    public static final Type<PhysicsBodySpawnPayload> TYPE = new Type<>(GooLib.loc("physics_body_spawn"));

    public record Entry(
            int bodyId,
            PhysicsShape shape,
            Vec3 position,
            Quaternionf rotation,
            MotionType motionType,
            int objectLayer,
            boolean entityCollidable,
            int visualBlockId,
            @Nullable RagdollVisual ragdollVisual
    ) {
    }

    public static final StreamCodec<FriendlyByteBuf, PhysicsBodySpawnPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.entries.size());
                for (Entry e : payload.entries) {
                    buf.writeVarInt(e.bodyId);
                    PhysicsShape.STREAM_CODEC.encode(buf, e.shape);
                    buf.writeDouble(e.position.x);
                    buf.writeDouble(e.position.y);
                    buf.writeDouble(e.position.z);
                    PhysicsShape.QUAT_STREAM.encode(buf, e.rotation);
                    MotionType.STREAM_CODEC.encode(buf, e.motionType);
                    buf.writeVarInt(e.objectLayer);
                    buf.writeBoolean(e.entityCollidable);
                    buf.writeVarInt(e.visualBlockId);
                    buf.writeBoolean(e.ragdollVisual != null);
                    if (e.ragdollVisual != null) {
                        RagdollVisual.STREAM_CODEC.encode(buf, e.ragdollVisual);
                    }
                }
            },
            buf -> {
                int count = buf.readVarInt();
                List<Entry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    int id = buf.readVarInt();
                    PhysicsShape shape = PhysicsShape.STREAM_CODEC.decode(buf);
                    Vec3 pos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
                    Quaternionf rot = PhysicsShape.QUAT_STREAM.decode(buf);
                    MotionType motionType = MotionType.STREAM_CODEC.decode(buf);
                    int layer = buf.readVarInt();
                    boolean entityCollidable = buf.readBoolean();
                    int visualBlockId = buf.readVarInt();
                    RagdollVisual ragdollVisual = buf.readBoolean() ? RagdollVisual.STREAM_CODEC.decode(buf) : null;
                    entries.add(new Entry(id, shape, pos, rot, motionType, layer, entityCollidable, visualBlockId, ragdollVisual));
                }
                return new PhysicsBodySpawnPayload(entries);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
