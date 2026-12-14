package com.goo.goo_lib.client.shader.builtin;

import com.goo.goo_lib.client.shader.api.PostInstance;
import com.goo.goo_lib.client.shader.api.PostShader;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.util.impactframe.ImpactFrameInstance;
import com.goo.goo_lib.util.impactframe.ImpactFrameUtil;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.EnumSet;
import java.util.Set;

/**
 * Self-contained screen-space impact frame post-processing shader.
 * Driven by {@link ImpactFrameUtil#getActive()} and handles optional freeze-frame FBO capture
 * and world-to-screen focal projection.
 */
@OnlyIn(Dist.CLIENT)
public class ImpactFrameShader extends PostShader {

    /** Post-chain JSON location for impact frame rendering. */
    public static final ResourceLocation CHAIN_LOCATION = GooLib.loc("shaders/post/impact_frame.json");

    private final Matrix4f viewMatrix = new Matrix4f();
    private final Matrix4f viewProj = new Matrix4f();
    private final Vector4f clipPos = new Vector4f();

    /**
     * Constructs a new {@code ImpactFrameShader}.
     *
     * @param id unique identifier for this impact frame instance
     */
    public ImpactFrameShader(ResourceLocation id) {
        super(id, CHAIN_LOCATION, "final");
    }

    @Override
    public Set<RenderSpace> supportedSpaces() {
        return EnumSet.of(RenderSpace.SCREEN);
    }

    @Override
    public BlitMode blitMode(RenderSpace space) {
        return BlitMode.OPAQUE;
    }

    @Override
    public boolean isActive() {
        return ImpactFrameUtil.isActive();
    }

    @Override
    public void onBeforeScreenProcess(PostInstance instance, RenderLevelStageEvent event) {
        if (instance.postChain == null) return;
        ImpactFrameInstance active = ImpactFrameUtil.getActive();
        if (active == null) return;

        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();

        if (active.isFreezing() && !active.isFreezeCaptured()) {
            RenderTarget frozen = instance.postChain.getTempTarget("frozen");
            if (frozen != null) {
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, frozen.frameBufferId);
                GlStateManager._glBlitFrameBuffer(
                        0, 0, main.width, main.height,
                        0, 0, frozen.width, frozen.height,
                        GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST
                );
                frozen.copyDepthFrom(main);
                main.bindWrite(false);
            }
            active.markFreezeCaptured();
        }

        float focalU = 0.5F;
        float focalV = 0.5F;
        if (active.getSourcePos() != null) {
            var camera = mc.gameRenderer.getMainCamera();
            viewMatrix.identity()
                    .rotate((float) Math.toRadians(camera.getXRot()), 1.0F, 0.0F, 0.0F)
                    .rotate((float) Math.toRadians(camera.getYRot() + 180.0F), 0.0F, 1.0F, 0.0F)
                    .translate(-(float) camera.getPosition().x, -(float) camera.getPosition().y, -(float) camera.getPosition().z);
            viewProj.set(event.getProjectionMatrix()).mul(viewMatrix);
            Vec3 src = active.getSourcePos();
            clipPos.set((float) src.x, (float) src.y, (float) src.z, 1.0F).mul(viewProj);
            if (clipPos.w > 0.001F) {
                focalU = Mth.clamp((clipPos.x / clipPos.w) * 0.5F + 0.5F, 0.05F, 0.95F);
                focalV = Mth.clamp((clipPos.y / clipPos.w) * 0.5F + 0.5F, 0.05F, 0.95F);
            }
        }

        float progress = active.getProgress();
        float phase = active.getStyle().resolvePhase(progress, active.getDurationTicks());
        float useFrozen = (active.isFreezing() && active.isFreezeCaptured()) ? 1.0F : 0.0F;
        float starScale = active.isStarEnabled() ? active.getStarScale() : 0.0F;
        float timeSeed = (float) Math.floor(progress * Math.max(2, active.getDurationTicks() * 2))
                + (active.getStartTimeMs() % 997L) * 0.01F;

        int dark = active.getDarkColor();
        float darkR = ((dark >> 16) & 0xFF) / 255.0F;
        float darkG = ((dark >> 8) & 0xFF) / 255.0F;
        float darkB = (dark & 0xFF) / 255.0F;

        int light = active.getLightColor();
        float lightR = ((light >> 16) & 0xFF) / 255.0F;
        float lightG = ((light >> 8) & 0xFF) / 255.0F;
        float lightB = (light & 0xFF) / 255.0F;

        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        for (PostPass pass : instance.postChain.passes) {
            var eff = pass.getEffect();
            if (eff.getUniform("InSize") != null) eff.getUniform("InSize").set((float) w, (float) h);
            if (eff.getUniform("Progress") != null) eff.getUniform("Progress").set(progress);
            if (eff.getUniform("Phase") != null) eff.getUniform("Phase").set(phase);
            if (eff.getUniform("StyleId") != null) eff.getUniform("StyleId").set((float) active.getStyle().getStyleId());
            if (eff.getUniform("UseFrozen") != null) eff.getUniform("UseFrozen").set(useFrozen);
            if (eff.getUniform("FocalPoint") != null) eff.getUniform("FocalPoint").set(focalU, focalV);
            if (eff.getUniform("Threshold") != null) eff.getUniform("Threshold").set(active.getThreshold());
            if (eff.getUniform("EdgeStrength") != null) eff.getUniform("EdgeStrength").set(active.getEdgeStrength());
            if (eff.getUniform("StarScale") != null) eff.getUniform("StarScale").set(starScale);
            if (eff.getUniform("SpeedLinesIntensity") != null) eff.getUniform("SpeedLinesIntensity").set(active.getSpeedLinesIntensity());
            if (eff.getUniform("RadialZoom") != null) eff.getUniform("RadialZoom").set(active.getRadialZoom());
            if (eff.getUniform("DarkColor") != null) eff.getUniform("DarkColor").set(darkR, darkG, darkB);
            if (eff.getUniform("LightColor") != null) eff.getUniform("LightColor").set(lightR, lightG, lightB);
            if (eff.getUniform("TimeSeed") != null) eff.getUniform("TimeSeed").set(timeSeed);
        }
    }
}
