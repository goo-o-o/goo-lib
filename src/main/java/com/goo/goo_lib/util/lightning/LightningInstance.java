package com.goo.goo_lib.util.lightning;

import lombok.Getter;
import lombok.Setter;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Runtime state for an active point-to-point bolt, multi-hop chain, one-shot burst, or static area.
 */
@Getter
public class LightningInstance {

    public enum Mode {
        POINT_TO_POINT,
        CHAIN_POINTS,
        CHAIN_ENTITIES,
        BURST_ENTITY,
        BURST_POINT,
        AREA
    }

    /**
     * Individual arc spawned inside a one-shot {@link Mode#BURST_ENTITY}, {@link Mode#BURST_POINT}, or {@link Mode#AREA}.
     */
    public static final class SubArc {
        public final Vec3 start;
        public final Vec3 end;
        public final boolean startEntityRelative;
        public final int targetEntityId;
        public final long seed;
        public final int maxLifeTicks;
        public final float thicknessScale;
        public int ageTicks;

        public SubArc(
                Vec3 start,
                Vec3 end,
                boolean startEntityRelative,
                int targetEntityId,
                long seed,
                int maxLifeTicks,
                float thicknessScale
        ) {
            this.start = start;
            this.end = end;
            this.startEntityRelative = startEntityRelative;
            this.targetEntityId = targetEntityId;
            this.seed = seed;
            this.maxLifeTicks = Math.max(1, maxLifeTicks);
            this.thicknessScale = thicknessScale;
            this.ageTicks = 0;
        }
    }

    private final Mode mode;
    private final LightningConfig config;
    private final List<Vec3> points;
    private final int[] entityIds;
    private final int burstEntityId;
    @Nullable
    private final Vec3 areaCenter;
    private final float areaRadius;

    private long seed;
    private int ageTicks = 0;
    @Setter
    private boolean burstInitialized = false;
    private final List<SubArc> subArcs = new ArrayList<>();

    @Nullable
    @Setter
    private Supplier<Vec3> dynamicStart;
    @Nullable
    @Setter
    private Supplier<Vec3> dynamicEnd;
    @Nullable
    @Setter
    private Object customShaderEffect;

    public LightningInstance(
            Mode mode,
            LightningConfig config,
            List<Vec3> points,
            int[] entityIds,
            int burstEntityId,
            @Nullable Vec3 areaCenter,
            float areaRadius
    ) {
        this.mode = mode;
        this.config = config;
        this.points = points != null ? List.copyOf(points) : List.of();
        this.entityIds = entityIds != null ? entityIds.clone() : new int[0];
        this.burstEntityId = burstEntityId;
        this.areaCenter = areaCenter;
        this.areaRadius = areaRadius;
        this.seed = ThreadLocalRandom.current().nextLong();
    }

    /**
     * Advances age by one client tick and updates sub-arc lifetimes and jitter refreshes.
     *
     * @return {@code true} if this instance has expired and should be removed
     */
    public boolean tick() {
        this.ageTicks++;
        int refresh = this.config.getRefreshTicks();
        if (refresh > 0 && (this.ageTicks % refresh) == 0) {
            this.seed = ThreadLocalRandom.current().nextLong();
        }
        if (this.mode == Mode.BURST_ENTITY || this.mode == Mode.BURST_POINT || this.mode == Mode.AREA) {
            if (!this.subArcs.isEmpty()) {
                this.subArcs.removeIf(arc -> ++arc.ageTicks >= arc.maxLifeTicks);
            }
            return this.burstInitialized && this.subArcs.isEmpty();
        }
        return this.ageTicks >= getTotalLifetimeTicks();
    }

    /**
     * Returns the total lifetime in ticks, accounting for staggered chain hops.
     */
    public int getTotalLifetimeTicks() {
        int hopCount = switch (this.mode) {
            case CHAIN_POINTS -> Math.max(1, this.points.size() - 1);
            case CHAIN_ENTITIES -> Math.max(1, this.entityIds.length - 1);
            default -> 1;
        };
        return this.config.getDurationTicks() + (hopCount - 1) * Math.max(0, this.config.getHopDelayTicks());
    }
}
