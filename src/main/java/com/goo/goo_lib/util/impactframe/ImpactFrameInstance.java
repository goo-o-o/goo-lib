package com.goo.goo_lib.util.impactframe;

import lombok.Builder;
import lombok.Getter;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

@Getter
@Builder(builderClassName = "ImpactFrameInstanceBuilder", toBuilder = true)
public class ImpactFrameInstance {
    @Builder.Default public int durationTicks = 6;
    @Builder.Default public int freezeTicks = 3;
    @Builder.Default public ImpactFrameStyle style = ImpactFrameStyle.CLASSIC_CLASH;
    @Builder.Default public float threshold = 0.45F;
    @Builder.Default public float edgeStrength = 1.0F;
    @Builder.Default public boolean starEnabled = true;
    @Builder.Default public float starScale = 0.35F;
    @Builder.Default public float speedLinesIntensity = 0.85F;
    @Builder.Default public float radialZoom = 0.03F;
    @Builder.Default public int darkColor = 0x000000;
    @Builder.Default public int lightColor = 0xFFFFFF;
    @Builder.Default public float cameraRoll = 10.0F;
    @Builder.Default public float fovPunch = -14.0F;
    @Builder.Default public float screenShakeIntensity = 1.6F;
    @Builder.Default @Nullable public Vec3 sourcePos = null;
    @Builder.Default public double radius = 0.0;

    @Builder.Default private long startTimeMs = System.currentTimeMillis();
    @Builder.Default private int ticksElapsed = 0;
    @Builder.Default private boolean freezeCaptured = false;
    @Builder.Default private int rollDirection = 1;

    public void start() {
        this.durationTicks = Math.max(1, this.durationTicks);
        this.freezeTicks = Math.max(0, this.freezeTicks);
        this.startTimeMs = System.currentTimeMillis();
        this.ticksElapsed = 0;
        this.freezeCaptured = false;
        this.rollDirection = Math.random() < 0.5 ? -1 : 1;
    }

    public boolean tick() {
        this.ticksElapsed++;
        return isOver();
    }

    public boolean isOver() {
        int clampedDuration = Math.max(1, this.durationTicks);
        return this.ticksElapsed >= clampedDuration
                || (System.currentTimeMillis() - this.startTimeMs) >= (clampedDuration * 50L);
    }

    public float getProgress() {
        float totalMs = Math.max(1.0F, Math.max(1, this.durationTicks) * 50.0F);
        return Mth.clamp((System.currentTimeMillis() - this.startTimeMs) / totalMs, 0.0F, 1.0F);
    }

    public boolean isFreezing() {
        return this.freezeTicks > 0
                && (System.currentTimeMillis() - this.startTimeMs) < (this.freezeTicks * 50L);
    }

    public void markFreezeCaptured() {
        this.freezeCaptured = true;
    }

    public static class ImpactFrameInstanceBuilder {
        public ImpactFrameInstanceBuilder colors(int darkColor, int lightColor) {
            this.darkColor(darkColor);
            this.lightColor(lightColor);
            return this;
        }

        public ImpactFrameInstanceBuilder position(Vec3 pos, double radius) {
            this.sourcePos(pos);
            this.radius(radius);
            return this;
        }
    }
}
