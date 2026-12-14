package com.goo.goo_lib.client.shader.builtin;

import com.goo.goo_lib.client.shader.api.PostInstance;
import com.goo.goo_lib.client.shader.api.PostShader;
import com.goo.goo_lib.client.shader.api.RenderSpace;
import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.util.MotionBlurUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.Set;

/**
 * Self-contained screen-space camera motion blur post-processing shader.
 * Activated automatically whenever {@link MotionBlurUtil#isEnabled()} is {@code true}.
 */
@OnlyIn(Dist.CLIENT)
public class MotionBlurShader extends PostShader {

    /** Post-chain JSON location for camera velocity motion blur. */
    public static final ResourceLocation CHAIN_LOCATION = GooLib.loc("shaders/post/motion_blur.json");

    private final Matrix4f currentViewProj = new Matrix4f();
    private final Matrix4f invViewProj = new Matrix4f();
    private final Matrix4f prevViewProj = new Matrix4f();
    private final Vector3f camDelta = new Vector3f();
    private Vec3 prevCamPos = Vec3.ZERO;
    private boolean initialized = false;

    /**
     * Constructs a new {@code MotionBlurShader}.
     *
     * @param id unique identifier for this motion blur instance
     */
    public MotionBlurShader(ResourceLocation id) {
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
        return MotionBlurUtil.isEnabled();
    }

    @Override
    public void onBeforeScreenProcess(PostInstance instance, RenderLevelStageEvent event) {
        if (instance.postChain == null) return;
        Minecraft mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        Matrix4f viewMatrix = new Matrix4f()
                .rotate((float) Math.toRadians(camera.getXRot()), 1.0f, 0.0f, 0.0f)
                .rotate((float) Math.toRadians(camera.getYRot() + 180.0f), 0.0f, 1.0f, 0.0f)
                .translate(-(float) camera.getPosition().x, -(float) camera.getPosition().y, -(float) camera.getPosition().z);

        currentViewProj.set(event.getProjectionMatrix()).mul(viewMatrix).invert(invViewProj);
        Vec3 currentCamPos = camera.getPosition();
        if (!initialized) {
            prevViewProj.set(currentViewProj);
            prevCamPos = currentCamPos;
            initialized = true;
        }
        camDelta.set(
                (float) (currentCamPos.x - prevCamPos.x),
                (float) (currentCamPos.y - prevCamPos.y),
                (float) (currentCamPos.z - prevCamPos.z)
        );
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        for (PostPass pass : instance.postChain.passes) {
            var eff = pass.getEffect();
            if (eff.getUniform("InvViewProjMat") != null) eff.getUniform("InvViewProjMat").set(invViewProj);
            if (eff.getUniform("PrevViewProjMat") != null) eff.getUniform("PrevViewProjMat").set(prevViewProj);
            if (eff.getUniform("CameraPosDelta") != null) eff.getUniform("CameraPosDelta").set(camDelta);
            if (eff.getUniform("InSize") != null) eff.getUniform("InSize").set((float) w, (float) h);
        }
        prevViewProj.set(currentViewProj);
        prevCamPos = currentCamPos;
    }
}
