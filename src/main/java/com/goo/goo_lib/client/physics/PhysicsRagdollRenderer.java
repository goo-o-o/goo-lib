package com.goo.goo_lib.client.physics;

import com.goo.goo_lib.common.physics.ragdoll.RagdollVisual;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders ragdoll {@link ClientPhysicsMirror.MirroredBody} limbs using real Minecraft
 * {@link PlayerModel} / {@link EntityModel} {@link ModelPart}s and skins/textures.
 */
public final class PhysicsRagdollRenderer {
    private static final ResourceLocation PLAYER_ID = ResourceLocation.withDefaultNamespace("player");
    private static PlayerModel<?> cachedPlayerModel;
    private static final Map<EntityType<?>, Entity> DUMMY_ENTITIES = new ConcurrentHashMap<>();

    private PhysicsRagdollRenderer() {
    }

    public static void clearCache() {
        DUMMY_ENTITIES.clear();
        cachedPlayerModel = null;
    }

    public static boolean renderLimb(
            Minecraft mc,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            ClientPhysicsMirror.MirroredBody body,
            ClientPhysicsMirror.InterpolatedTransform tx,
            Vec3 cam,
            int packedLight
    ) {
        RagdollVisual visual = body.ragdollVisual;
        if (visual == null) return false;

        ModelPart part = null;
        ModelPart overlayPart = null;
        ResourceLocation texture = null;

        if (PLAYER_ID.equals(visual.entityTypeId())) {
            PlayerModel<?> playerModel = getPlayerModel(mc);
            part = resolvePlayerPart(playerModel, visual.partName());
            overlayPart = resolvePlayerOverlay(playerModel, visual.partName());
            texture = resolvePlayerSkin(mc, visual.playerSkinUuid());
        } else {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(visual.entityTypeId()).orElse(null);
            if (type != null) {
                Entity dummy = getOrCreateDummy(mc, type);
                EntityRenderer<?> rawRenderer = dummy != null
                        ? mc.getEntityRenderDispatcher().getRenderer(dummy)
                        : null;
                if (rawRenderer instanceof LivingEntityRenderer<?, ?> livingRenderer) {
                    @SuppressWarnings("unchecked")
                    LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>> lr =
                            (LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>>) livingRenderer;
                    EntityModel<?> model = lr.getModel();
                    part = resolveModelPart(model, visual.partName());
                    if (dummy instanceof LivingEntity le) {
                        try {
                            texture = lr.getTextureLocation(le);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }

        if (part == null || texture == null) {
            return false;
        }

        Vector3f cubeCenterOffset = computeCubeCenterOffset(part);
        float savedX = part.x;
        float savedY = part.y;
        float savedZ = part.z;
        float savedXR = part.xRot;
        float savedYR = part.yRot;
        float savedZR = part.zRot;

        poseStack.pushPose();
        poseStack.translate(tx.position().x - cam.x, tx.position().y - cam.y, tx.position().z - cam.z);
        poseStack.mulPose(tx.rotation());
        poseStack.scale(-1.0f, -1.0f, 1.0f);
        poseStack.translate(-cubeCenterOffset.x, -cubeCenterOffset.y, -cubeCenterOffset.z);

        part.setPos(0f, 0f, 0f);
        part.setRotation(0f, 0f, 0f);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        part.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);

        if (overlayPart != null) {
            float ox = overlayPart.x, oy = overlayPart.y, oz = overlayPart.z;
            float oxr = overlayPart.xRot, oyr = overlayPart.yRot, ozr = overlayPart.zRot;
            overlayPart.setPos(0f, 0f, 0f);
            overlayPart.setRotation(0f, 0f, 0f);
            overlayPart.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
            overlayPart.setPos(ox, oy, oz);
            overlayPart.setRotation(oxr, oyr, ozr);
        }

        part.setPos(savedX, savedY, savedZ);
        part.setRotation(savedXR, savedYR, savedZR);
        poseStack.popPose();
        return true;
    }

    private static PlayerModel<?> getPlayerModel(Minecraft mc) {
        if (cachedPlayerModel == null) {
            cachedPlayerModel = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        }
        return cachedPlayerModel;
    }

    private static ResourceLocation resolvePlayerSkin(Minecraft mc, @Nullable UUID uuid) {
        if (uuid != null && mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(uuid);
            if (info != null) {
                return info.getSkin().texture();
            }
            return DefaultPlayerSkin.get(uuid).texture();
        }
        return DefaultPlayerSkin.getDefaultTexture();
    }

    @Nullable
    private static ModelPart resolvePlayerPart(PlayerModel<?> model, String partName) {
        return switch (partName) {
            case "head" -> model.head;
            case "body" -> model.body;
            case "left_arm" -> model.leftArm;
            case "right_arm" -> model.rightArm;
            case "left_leg" -> model.leftLeg;
            case "right_leg" -> model.rightLeg;
            default -> null;
        };
    }

    @Nullable
    private static ModelPart resolvePlayerOverlay(PlayerModel<?> model, String partName) {
        return switch (partName) {
            case "head" -> model.hat;
            case "body" -> model.jacket;
            case "left_arm" -> model.leftSleeve;
            case "right_arm" -> model.rightSleeve;
            case "left_leg" -> model.leftPants;
            case "right_leg" -> model.rightPants;
            default -> null;
        };
    }

    @Nullable
    private static ModelPart resolveModelPart(EntityModel<?> model, String partName) {
        if (model instanceof HierarchicalModel<?> hm) {
            ModelPart found = ClientModelPartExtractor.findPartByName(hm.root(), partName);
            if (found != null) return found;
        }
        // Fallback: inspect ModelPart fields on AgeableListModel / custom EntityModel subclasses
        for (Class<?> cls = model.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field f : cls.getDeclaredFields()) {
                if (ModelPart.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        ModelPart mp = (ModelPart) f.get(model);
                        if (mp != null) {
                            if (f.getName().equalsIgnoreCase(partName) || toSnakeCase(f.getName()).equals(partName)) {
                                return mp;
                            }
                            ModelPart nested = ClientModelPartExtractor.findPartByName(mp, partName);
                            if (nested != null) return nested;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return null;
    }

    private static String toSnakeCase(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isUpperCase(c)) {
                if (!sb.isEmpty()) sb.append('_');
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static Vector3f computeCubeCenterOffset(ModelPart part) {
        List<ModelPart.Cube> cubes = ClientModelPartExtractor.getCubes(part);
        if (cubes.isEmpty()) return new Vector3f();
        Vector3f min = new Vector3f(Float.MAX_VALUE);
        Vector3f max = new Vector3f(-Float.MAX_VALUE);
        for (ModelPart.Cube c : cubes) {
            min.min(new Vector3f(c.minX, c.minY, c.minZ));
            max.max(new Vector3f(c.maxX, c.maxY, c.maxZ));
        }
        return min.add(max, new Vector3f()).mul(0.5f / 16.0f);
    }

    @Nullable
    private static Entity getOrCreateDummy(Minecraft mc, EntityType<?> type) {
        if (mc.level == null) return null;
        return DUMMY_ENTITIES.computeIfAbsent(type, t -> {
            try {
                return t.create(mc.level);
            } catch (Throwable ignored) {
                return null;
            }
        });
    }
}
