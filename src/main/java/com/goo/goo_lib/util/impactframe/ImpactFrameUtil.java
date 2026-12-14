package com.goo.goo_lib.util.impactframe;

import com.goo.goo_lib.util.screenshake.ScreenShakeUtil;
import com.goo.goo_lib.util.screenshake.ShakeInstance;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
public class ImpactFrameUtil {

    @Nullable
    private static ImpactFrameInstance activeInstance = null;

    public static void trigger(ImpactFrameInstance instance) {
        if (instance == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (instance.getSourcePos() != null && instance.getRadius() > 0.0) {
            if (mc.player == null || mc.player.position().distanceTo(instance.getSourcePos()) > instance.getRadius()) {
                return;
            }
        }
        instance.start();
        activeInstance = instance;

        float intensity = instance.getScreenShakeIntensity();
        if (intensity > 0.0F) {
            int duration = instance.getDurationTicks();
            ScreenShakeUtil.addShake(
                    ShakeInstance.builder()
                            .identifier("impact_frame")
                            .durationTicks(Math.max(5, duration + 3))
                            .fadeInTicks(0)
                            .fadeOutTicks(Math.max(3, duration))
                            .speed(2.2F)
                            .motionBlur(false)
                            .bounds(0.25F * intensity, 0.25F * intensity)
                            .rotation(2.2F * intensity, 2.2F * intensity, 2.5F * intensity)
                            .build()
            );
        }
    }

    public static void clear() {
        activeInstance = null;
    }

    @Nullable
    public static ImpactFrameInstance getActive() {
        if (activeInstance != null && activeInstance.isOver()) {
            activeInstance = null;
        }
        return activeInstance;
    }

    public static boolean isActive() {
        return getActive() != null && !Minecraft.getInstance().isPaused();
    }

    public static void clientTick() {
        if (activeInstance != null && !Minecraft.getInstance().isPaused()) {
            if (activeInstance.tick()) {
                activeInstance = null;
            }
        }
    }

    public static float getCameraRollOffset() {
        if (!isActive()) return 0.0F;
        ImpactFrameInstance active = getActive();
        if (active == null || active.getCameraRoll() == 0.0F) return 0.0F;

        float p = active.getProgress();
        float envelope;
        if (p < 0.65F) {
            envelope = 1.0F;
        } else {
            float t = 1.0F - ((p - 0.65F) / 0.35F);
            envelope = t * t;
        }
        return active.getRollDirection() * active.getCameraRoll() * envelope;
    }

    public static float getFovOffset() {
        if (!isActive()) return 0.0F;
        ImpactFrameInstance active = getActive();
        if (active == null || active.getFovPunch() == 0.0F) return 0.0F;

        float p = active.getProgress();
        if (p < 0.55F) {
            return active.getFovPunch() * (1.0F - 0.15F * p);
        } else {
            float t = (p - 0.55F) / 0.45F;
            return -active.getFovPunch() * 0.35F * (1.0F - t);
        }
    }
}
