package com.goo.goo_lib.client.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

/**
 * Renders physics bodies that have a {@code visualBlock} assigned using Minecraft's
 * native {@code BlockRenderDispatcher} and world block+sky lighting.
 */
public final class PhysicsBodyRenderer {
    private PhysicsBodyRenderer() {
    }

    public static void render(RenderLevelStageEvent event) {
        var bodies = ClientPhysicsMirror.getBodies();
        if (bodies.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        var blockRenderer = mc.getBlockRenderer();
        PoseStack poseStack = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean renderedAny = false;

        for (ClientPhysicsMirror.MirroredBody body : bodies) {
            ClientPhysicsMirror.InterpolatedTransform tx = body.interpolate(partialTick);
            int packedLight = LevelRenderer.getLightColor(mc.level, BlockPos.containing(tx.position()));

            if (body.ragdollVisual != null) {
                if (PhysicsRagdollRenderer.renderLimb(mc, poseStack, bufferSource, body, tx, cam, packedLight)) {
                    renderedAny = true;
                    continue;
                }
            }

            if (body.visualBlock == null || body.visualBlock.isAir()) {
                continue;
            }
            Vector3f half = body.shape.approximateHalfExtents();

            poseStack.pushPose();
            poseStack.translate(tx.position().x - cam.x, tx.position().y - cam.y, tx.position().z - cam.z);
            poseStack.mulPose(tx.rotation());
            poseStack.scale(half.x * 2.0f, half.y * 2.0f, half.z * 2.0f);
            poseStack.translate(-0.5f, -0.5f, -0.5f);

            blockRenderer.renderSingleBlock(body.visualBlock, poseStack, bufferSource, packedLight, OverlayTexture.NO_OVERLAY);
            poseStack.popPose();
            renderedAny = true;
        }

        if (renderedAny) {
            bufferSource.endBatch();
        }
    }
}
