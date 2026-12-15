package com.goo.goo_lib.common.physics.ragdoll;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * Visual metadata attaching a physics body to a named {@code ModelPart} of a player or entity model.
 */
public record RagdollVisual(
        ResourceLocation entityTypeId,
        String partName,
        @Nullable UUID playerSkinUuid
) {
    public static final Codec<RagdollVisual> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("entity_type").forGetter(RagdollVisual::entityTypeId),
            Codec.STRING.fieldOf("part_name").forGetter(RagdollVisual::partName),
            UUIDUtil.CODEC.optionalFieldOf("player_skin_uuid").forGetter(v -> Optional.ofNullable(v.playerSkinUuid))
    ).apply(instance, (id, part, uuidOpt) -> new RagdollVisual(id, part, uuidOpt.orElse(null))));

    public static final StreamCodec<FriendlyByteBuf, RagdollVisual> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeResourceLocation(v.entityTypeId);
                buf.writeUtf(v.partName);
                buf.writeBoolean(v.playerSkinUuid != null);
                if (v.playerSkinUuid != null) {
                    buf.writeUUID(v.playerSkinUuid);
                }
            },
            buf -> {
                ResourceLocation id = buf.readResourceLocation();
                String part = buf.readUtf();
                UUID uuid = buf.readBoolean() ? buf.readUUID() : null;
                return new RagdollVisual(id, part, uuid);
            }
    );
}
