package com.goo.goo_lib.client.physics;

import com.goo.goo_lib.common.physics.api.MotionType;
import com.goo.goo_lib.common.physics.api.PhysicsShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Toggleable wireframe debug renderer for mirrored client physics bodies.
 */
public final class PhysicsDebugRenderer {
    private static final int CIRCLE_SEGMENTS = 24;
    private static volatile boolean enabled = false;

    private PhysicsDebugRenderer() {
    }

    public static void setEnabled(boolean enabled) {
        PhysicsDebugRenderer.enabled = enabled;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void render(RenderLevelStageEvent event) {
        if (!enabled) return;
        var bodies = ClientPhysicsMirror.getBodies();
        if (bodies.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.lines());
        PoseStack poseStack = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);

        for (ClientPhysicsMirror.MirroredBody body : bodies) {
            ClientPhysicsMirror.InterpolatedTransform tx = body.interpolate(partialTick);
            float r, g, b;
            if (body.motionType == MotionType.STATIC) {
                r = 0.6f; g = 0.6f; b = 0.6f;
            } else if (body.motionType == MotionType.KINEMATIC) {
                r = 1.0f; g = 0.85f; b = 0.2f;
            } else if (body.isAwake()) {
                r = 0.2f; g = 1.0f; b = 0.35f;
            } else {
                r = 0.3f; g = 0.6f; b = 1.0f;
            }

            poseStack.pushPose();
            poseStack.translate(tx.position().x - cam.x, tx.position().y - cam.y, tx.position().z - cam.z);
            poseStack.mulPose(tx.rotation());
            renderShape(poseStack, consumer, body.shape, r, g, b, 1.0f);
            poseStack.popPose();
        }
        bufferSource.endBatch(RenderType.lines());
    }

    /**
     * Renders a vanilla-style black block selection outline around {@code body}.
     */
    public static void renderSelectionOutline(RenderLevelStageEvent event, ClientPhysicsMirror.MirroredBody body) {
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.lines());
        PoseStack poseStack = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        ClientPhysicsMirror.InterpolatedTransform tx = body.interpolate(partialTick);

        poseStack.pushPose();
        poseStack.translate(tx.position().x - cam.x, tx.position().y - cam.y, tx.position().z - cam.z);
        poseStack.mulPose(tx.rotation());
        poseStack.scale(1.004f, 1.004f, 1.004f);
        renderShape(poseStack, consumer, body.shape, 0.0f, 0.0f, 0.0f, 0.4f);
        poseStack.popPose();
        bufferSource.endBatch(RenderType.lines());
    }

    private static void renderShape(PoseStack poseStack, VertexConsumer consumer, PhysicsShape shape, float r, float g, float b, float a) {
        switch (shape) {
            case PhysicsShape.Box box -> {
                Vector3f h = box.halfExtents();
                LevelRenderer.renderLineBox(poseStack, consumer, -h.x, -h.y, -h.z, h.x, h.y, h.z, r, g, b, a);
            }
            case PhysicsShape.Sphere sphere -> {
                float rad = sphere.radius();
                drawCircleXY(poseStack, consumer, 0f, rad, r, g, b, a);
                drawCircleXZ(poseStack, consumer, 0f, rad, r, g, b, a);
                drawCircleYZ(poseStack, consumer, 0f, rad, r, g, b, a);
            }
            case PhysicsShape.Capsule capsule -> {
                float rad = capsule.radius();
                float hh = capsule.halfHeight();
                drawCircleXZ(poseStack, consumer, hh, rad, r, g, b, a);
                drawCircleXZ(poseStack, consumer, -hh, rad, r, g, b, a);
                drawLine(poseStack, consumer, rad, -hh, 0, rad, hh, 0, r, g, b, a);
                drawLine(poseStack, consumer, -rad, -hh, 0, -rad, hh, 0, r, g, b, a);
                drawLine(poseStack, consumer, 0, -hh, rad, 0, hh, rad, r, g, b, a);
                drawLine(poseStack, consumer, 0, -hh, -rad, 0, hh, -rad, r, g, b, a);
                drawSemiCircleXY(poseStack, consumer, hh, rad, true, r, g, b, a);
                drawSemiCircleXY(poseStack, consumer, -hh, rad, false, r, g, b, a);
                drawSemiCircleYZ(poseStack, consumer, hh, rad, true, r, g, b, a);
                drawSemiCircleYZ(poseStack, consumer, -hh, rad, false, r, g, b, a);
            }
            case PhysicsShape.Cylinder cyl -> {
                float rad = cyl.radius();
                float hh = cyl.halfHeight();
                drawCircleXZ(poseStack, consumer, hh, rad, r, g, b, a);
                drawCircleXZ(poseStack, consumer, -hh, rad, r, g, b, a);
                for (int i = 0; i < 8; i++) {
                    double ang = (Math.PI * 2.0 * i) / 8.0;
                    float x = (float) (Math.cos(ang) * rad);
                    float z = (float) (Math.sin(ang) * rad);
                    drawLine(poseStack, consumer, x, -hh, z, x, hh, z, r, g, b, a);
                }
            }
            case PhysicsShape.ConvexHull hull -> {
                Vector3f h = hull.approximateHalfExtents();
                LevelRenderer.renderLineBox(poseStack, consumer, -h.x, -h.y, -h.z, h.x, h.y, h.z, r, g, b, a);
            }
            case PhysicsShape.Compound comp -> {
                for (PhysicsShape.SubShape sub : comp.children()) {
                    poseStack.pushPose();
                    poseStack.translate(sub.offset().x, sub.offset().y, sub.offset().z);
                    poseStack.mulPose(new Quaternionf(sub.rotation()));
                    renderShape(poseStack, consumer, sub.shape(), r, g, b, a);
                    poseStack.popPose();
                }
            }
        }
    }

    private static void drawCircleXZ(PoseStack poseStack, VertexConsumer consumer, float y, float radius, float r, float g, float b, float a) {
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double a0 = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            double a1 = (Math.PI * 2.0 * (i + 1)) / CIRCLE_SEGMENTS;
            drawLine(poseStack, consumer,
                    (float) (Math.cos(a0) * radius), y, (float) (Math.sin(a0) * radius),
                    (float) (Math.cos(a1) * radius), y, (float) (Math.sin(a1) * radius),
                    r, g, b, a);
        }
    }

    private static void drawCircleXY(PoseStack poseStack, VertexConsumer consumer, float z, float radius, float r, float g, float b, float a) {
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double a0 = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            double a1 = (Math.PI * 2.0 * (i + 1)) / CIRCLE_SEGMENTS;
            drawLine(poseStack, consumer,
                    (float) (Math.cos(a0) * radius), (float) (Math.sin(a0) * radius), z,
                    (float) (Math.cos(a1) * radius), (float) (Math.sin(a1) * radius), z,
                    r, g, b, a);
        }
    }

    private static void drawCircleYZ(PoseStack poseStack, VertexConsumer consumer, float x, float radius, float r, float g, float b, float a) {
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double a0 = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            double a1 = (Math.PI * 2.0 * (i + 1)) / CIRCLE_SEGMENTS;
            drawLine(poseStack, consumer,
                    x, (float) (Math.sin(a0) * radius), (float) (Math.cos(a0) * radius),
                    x, (float) (Math.sin(a1) * radius), (float) (Math.cos(a1) * radius),
                    r, g, b, a);
        }
    }

    private static void drawSemiCircleXY(PoseStack poseStack, VertexConsumer consumer, float yOffset, float radius, boolean top, float r, float g, float b, float a) {
        int half = CIRCLE_SEGMENTS / 2;
        double start = top ? 0.0 : Math.PI;
        for (int i = 0; i < half; i++) {
            double a0 = start + (Math.PI * i) / half;
            double a1 = start + (Math.PI * (i + 1)) / half;
            drawLine(poseStack, consumer,
                    (float) (Math.cos(a0) * radius), yOffset + (float) (Math.sin(a0) * radius), 0f,
                    (float) (Math.cos(a1) * radius), yOffset + (float) (Math.sin(a1) * radius), 0f,
                    r, g, b, a);
        }
    }

    private static void drawSemiCircleYZ(PoseStack poseStack, VertexConsumer consumer, float yOffset, float radius, boolean top, float r, float g, float b, float a) {
        int half = CIRCLE_SEGMENTS / 2;
        double start = top ? 0.0 : Math.PI;
        for (int i = 0; i < half; i++) {
            double a0 = start + (Math.PI * i) / half;
            double a1 = start + (Math.PI * (i + 1)) / half;
            drawLine(poseStack, consumer,
                    0f, yOffset + (float) (Math.sin(a0) * radius), (float) (Math.cos(a0) * radius),
                    0f, yOffset + (float) (Math.sin(a1) * radius), (float) (Math.cos(a1) * radius),
                    r, g, b, a);
        }
    }

    private static void drawLine(PoseStack poseStack, VertexConsumer consumer,
                                 float x1, float y1, float z1, float x2, float y2, float z2,
                                 float r, float g, float b, float a) {
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6f) len = 1.0f;
        float nx = dx / len;
        float ny = dy / len;
        float nz = dz / len;
        consumer.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        consumer.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
    }
}
