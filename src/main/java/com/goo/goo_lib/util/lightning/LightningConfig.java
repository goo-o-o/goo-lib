package com.goo.goo_lib.util.lightning;

import com.goo.goo_lib.util.GLCodecs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import lombok.Builder;
import lombok.Getter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import java.util.Locale;

/**
 * Full configuration for lightning bolts, multi-hop chains, one-shot bursts, and static areas.
 *
 * <h3>SNBT / Codec Parameter Reference</h3>
 * When parsed via {@link #fromTag(CompoundTag)} (e.g. {@code /lightning ... custom { ... }}) or {@link #CODEC},
 * all keys are optional and default to {@code LightningConfig.builder().build()} (or the specified {@code style} preset):
 *
 * <p><b>Preset Base</b>
 * <ul>
 *   <li>{@code style} ({@link LightningStyle}) — {@code "electric_blue"}, {@code "void_purple"}, {@code "solar_gold"}, {@code "crimson_red"}, {@code "emerald_arc"}, {@code "static_spark"}</li>
 * </ul>
 *
 * <p><b>Colors ({@link GLCodecs#UNIVERSAL_COLOR_CODEC})</b> — accepts {@code "#RRGGBB"}, {@code "#AARRGGBB"}, ARGB int, or {@code [r,g,b]} / {@code [r,g,b,a]}
 * <ul>
 *   <li>{@code core_color} (default {@code "#FFFFFF"}) — inner core color</li>
 *   <li>{@code outer_color} (default {@code "#38D6FF"}) — outer halo color</li>
 * </ul>
 *
 * <p><b>Geometry</b>
 * <ul>
 *   <li>{@code thickness} (float, default {@code 0.085}) — base half-width of the ribbon in blocks</li>
 *   <li>{@code jaggedness} / {@code erraticness} (float, default {@code 0.35}) — midpoint displacement ratio</li>
 *   <li>{@code subdivisions} (int {@code 1..6}, default {@code 4}) — recursive midpoint-displacement depth</li>
 *   <li>{@code smoothing_iterations} / {@code smoothing} (int {@code 0..3}, default {@code 0}) — Chaikin smoothing ({@code 0} = sharp, {@code 1..2} = plasma)</li>
 * </ul>
 *
 * <p><b>Branching &amp; Tapering</b>
 * <ul>
 *   <li>{@code branch_chance} / {@code branching} (float {@code 0..1}, default {@code 0.35}) — probability of spawning a fork at each midpoint</li>
 *   <li>{@code max_branch_depth} (int, default {@code 2}) — maximum recursive branch depth</li>
 *   <li>{@code branch_length_scale} (float, default {@code 0.45}) — length multiplier for child branches</li>
 *   <li>{@code branch_thickness_scale} (float, default {@code 0.55}) — thickness multiplier for child branches</li>
 *   <li>{@code start_taper} (float {@code 0..0.5}, default {@code 0.10}) — fraction of bolt tapered at the start</li>
 *   <li>{@code end_taper} (float {@code 0..0.5}, default {@code 0.14}) — fraction of bolt tapered at the end</li>
 * </ul>
 *
 * <p><b>Lifetime &amp; Fade</b>
 * <ul>
 *   <li>{@code duration_ticks} (int, default {@code 6}) — lifetime of each bolt/arc in ticks (20 ticks = 1s)</li>
 *   <li>{@code fade_mode} ({@link LightningFadeMode}, default {@code "shrink_and_fade"}) — {@code "instant"}, {@code "fast_fade"}, {@code "shrink_and_fade"}, {@code "travel_and_fade"}</li>
 *   <li>{@code fade_out_ticks} (int, default {@code 4}) — ticks at the end of {@code duration_ticks} spent fading/shrinking</li>
 *   <li>{@code travel_ticks} (int, default {@code 2}) — ticks spent traveling start-to-end in {@code "travel_and_fade"}</li>
 *   <li>{@code hop_delay_ticks} (int, default {@code 1}) — delay between consecutive chain hops</li>
 *   <li>{@code refresh_ticks} (int, default {@code 2}) — ticks between procedural jitter refreshes ({@code 0} = static)</li>
 *   <li>{@code lifetime_jitter} (float {@code 0..1}, default {@code 0.0}) — randomizes each burst arc's lifetime by {@code ±lifetime_jitter}</li>
 *   <li>{@code thickness_jitter} (float {@code 0..1}, default {@code 0.0}) — randomizes each burst arc's thickness by {@code ±thickness_jitter}</li>
 * </ul>
 *
 * <p><b>One-Shot Burst / Area</b>
 * <ul>
 *   <li>{@code burst_count} (int, default {@code 6}) — number of arcs fired in a single {@code BURST} or {@code AREA} call</li>
 *   <li>{@code burst_radius} (float, default {@code 3.0}) — search radius in blocks for snapping arcs onto nearby mobs &amp; solid blocks</li>
 *   <li>{@code arc_length} (float, default {@code 1.1}) — fallback arc length in open air</li>
 * </ul>
 *
 * <p><b>Bloom &amp; Shader</b>
 * <ul>
 *   <li>{@code render_mode} ({@link LightningRenderMode}, default {@code "billboard_2d"}) — {@code "2d"}/{@code "billboard_2d"} (camera-facing analytical ribbon) or {@code "3d"}/{@code "cuboid_3d"} (continuous 3D square tube with inverted-hull outline)</li>
 *   <li>{@code bloom_enabled} (boolean, default {@code true}) — enables HDR bloom pass</li>
 *   <li>{@code bloom_intensity} (float, default {@code 0.70}) — normalized HDR bloom intensity</li>
 *   <li>{@code bloom_spread} (float, default {@code 1.0}) — bloom spread multiplier</li>
 *   <li>{@code edge_sharpness} (float, default {@code 2.2}) — radial falloff exponent (higher = crisper core)</li>
 *   <li>{@code core_ratio} / {@code edge_to_core_ratio} (float {@code 0..1}, default {@code 0.42}) — {@code 0.0} = pure edge color, {@code 1.0} = pure core color</li>
 *   <li>{@code additive} / {@code blend_mode} (boolean / {@code "additive"} | {@code "translucent"}, default {@code true}) — {@code false}/{@code "translucent"} lets dark/black cores render solidly</li>
 * </ul>
 */
@Getter
@Builder(toBuilder = true)
public class LightningConfig {

    private static final Codec<LightningFadeMode> FADE_MODE_CODEC = Codec.STRING.comapFlatMap(
            str -> {
                try {
                    return DataResult.success(LightningFadeMode.valueOf(str.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    return DataResult.error(() -> "Unknown fade_mode: " + str);
                }
            },
            mode -> mode.name().toLowerCase(Locale.ROOT)
    );

    private static final Codec<LightningRenderMode> RENDER_MODE_CODEC = Codec.STRING.comapFlatMap(
            str -> switch (str.toLowerCase(Locale.ROOT)) {
                case "2d", "billboard_2d" -> DataResult.success(LightningRenderMode.BILLBOARD_2D);
                case "3d", "cuboid_3d" -> DataResult.success(LightningRenderMode.CUBOID_3D);
                default -> DataResult.error(() -> "Unknown render_mode: " + str);
            },
            mode -> mode.name().toLowerCase(Locale.ROOT)
    );

    private record GeometryPart(
            int coreColor, int outerColor, float thickness, float jaggedness,
            int subdivisions, int smoothingIterations, float branchChance, int maxBranchDepth,
            float branchLengthScale, float branchThicknessScale, float startTaper, float endTaper
    ) {
        static final MapCodec<GeometryPart> MAP_CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
                GLCodecs.UNIVERSAL_COLOR_CODEC.optionalFieldOf("core_color", 0xFFFFFF).forGetter(GeometryPart::coreColor),
                GLCodecs.UNIVERSAL_COLOR_CODEC.optionalFieldOf("outer_color", 0x38D6FF).forGetter(GeometryPart::outerColor),
                Codec.FLOAT.optionalFieldOf("thickness", 0.085F).forGetter(GeometryPart::thickness),
                Codec.FLOAT.optionalFieldOf("jaggedness", 0.35F).forGetter(GeometryPart::jaggedness),
                Codec.INT.optionalFieldOf("subdivisions", 4).forGetter(GeometryPart::subdivisions),
                Codec.INT.optionalFieldOf("smoothing_iterations", 0).forGetter(GeometryPart::smoothingIterations),
                Codec.FLOAT.optionalFieldOf("branch_chance", 0.35F).forGetter(GeometryPart::branchChance),
                Codec.INT.optionalFieldOf("max_branch_depth", 2).forGetter(GeometryPart::maxBranchDepth),
                Codec.FLOAT.optionalFieldOf("branch_length_scale", 0.45F).forGetter(GeometryPart::branchLengthScale),
                Codec.FLOAT.optionalFieldOf("branch_thickness_scale", 0.55F).forGetter(GeometryPart::branchThicknessScale),
                Codec.FLOAT.optionalFieldOf("start_taper", 0.10F).forGetter(GeometryPart::startTaper),
                Codec.FLOAT.optionalFieldOf("end_taper", 0.14F).forGetter(GeometryPart::endTaper)
        ).apply(inst, GeometryPart::new));

        static GeometryPart from(LightningConfig c) {
            return new GeometryPart(
                    c.coreColor, c.outerColor, c.thickness, c.jaggedness,
                    c.subdivisions, c.smoothingIterations, c.branchChance, c.maxBranchDepth,
                    c.branchLengthScale, c.branchThicknessScale, c.startTaper, c.endTaper
            );
        }
    }

    private record RenderAndBurstPart(
            int durationTicks, LightningFadeMode fadeMode, int fadeOutTicks,
            int travelTicks, int hopDelayTicks, int refreshTicks,
            float lifetimeJitter, float thicknessJitter,
            int burstCount, float burstRadius, float arcLength,
            boolean bloomEnabled, float bloomIntensity, float bloomSpread,
            float edgeSharpness, float coreRatio
    ) {
        static final MapCodec<RenderAndBurstPart> MAP_CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
                Codec.INT.optionalFieldOf("duration_ticks", 6).forGetter(RenderAndBurstPart::durationTicks),
                FADE_MODE_CODEC.optionalFieldOf("fade_mode", LightningFadeMode.SHRINK_AND_FADE).forGetter(RenderAndBurstPart::fadeMode),
                Codec.INT.optionalFieldOf("fade_out_ticks", 4).forGetter(RenderAndBurstPart::fadeOutTicks),
                Codec.INT.optionalFieldOf("travel_ticks", 2).forGetter(RenderAndBurstPart::travelTicks),
                Codec.INT.optionalFieldOf("hop_delay_ticks", 1).forGetter(RenderAndBurstPart::hopDelayTicks),
                Codec.INT.optionalFieldOf("refresh_ticks", 2).forGetter(RenderAndBurstPart::refreshTicks),
                Codec.FLOAT.optionalFieldOf("lifetime_jitter", 0.0F).forGetter(RenderAndBurstPart::lifetimeJitter),
                Codec.FLOAT.optionalFieldOf("thickness_jitter", 0.0F).forGetter(RenderAndBurstPart::thicknessJitter),
                Codec.INT.optionalFieldOf("burst_count", 6).forGetter(RenderAndBurstPart::burstCount),
                Codec.FLOAT.optionalFieldOf("burst_radius", 3.0F).forGetter(RenderAndBurstPart::burstRadius),
                Codec.FLOAT.optionalFieldOf("arc_length", 1.1F).forGetter(RenderAndBurstPart::arcLength),
                Codec.BOOL.optionalFieldOf("bloom_enabled", true).forGetter(RenderAndBurstPart::bloomEnabled),
                Codec.FLOAT.optionalFieldOf("bloom_intensity", 0.70F).forGetter(RenderAndBurstPart::bloomIntensity),
                Codec.FLOAT.optionalFieldOf("bloom_spread", 1.0F).forGetter(RenderAndBurstPart::bloomSpread),
                Codec.FLOAT.optionalFieldOf("edge_sharpness", 2.2F).forGetter(RenderAndBurstPart::edgeSharpness),
                Codec.FLOAT.optionalFieldOf("core_ratio", 0.42F).forGetter(RenderAndBurstPart::coreRatio)
        ).apply(inst, RenderAndBurstPart::new));

        static RenderAndBurstPart from(LightningConfig c) {
            return new RenderAndBurstPart(
                    c.durationTicks, c.fadeMode, c.fadeOutTicks,
                    c.travelTicks, c.hopDelayTicks, c.refreshTicks,
                    c.lifetimeJitter, c.thicknessJitter,
                    c.burstCount, c.burstRadius, c.arcLength,
                    c.bloomEnabled, c.bloomIntensity, c.bloomSpread,
                    c.edgeSharpness, c.coreRatio
            );
        }
    }

    /** Codec for serializing/deserializing {@link LightningConfig} using {@link GLCodecs#UNIVERSAL_COLOR_CODEC}. */
    public static final Codec<LightningConfig> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            GeometryPart.MAP_CODEC.forGetter(GeometryPart::from),
            RenderAndBurstPart.MAP_CODEC.forGetter(RenderAndBurstPart::from),
            Codec.BOOL.optionalFieldOf("additive", true).forGetter(LightningConfig::isAdditive),
            RENDER_MODE_CODEC.optionalFieldOf("render_mode", LightningRenderMode.BILLBOARD_2D).forGetter(LightningConfig::getRenderMode)
    ).apply(inst, (g, r, additive, renderMode) -> LightningConfig.builder()
            .coreColor(g.coreColor())
            .outerColor(g.outerColor())
            .thickness(g.thickness())
            .jaggedness(g.jaggedness())
            .subdivisions(g.subdivisions())
            .smoothingIterations(g.smoothingIterations())
            .branchChance(g.branchChance())
            .maxBranchDepth(g.maxBranchDepth())
            .branchLengthScale(g.branchLengthScale())
            .branchThicknessScale(g.branchThicknessScale())
            .startTaper(g.startTaper())
            .endTaper(g.endTaper())
            .durationTicks(r.durationTicks())
            .fadeMode(r.fadeMode())
            .fadeOutTicks(r.fadeOutTicks())
            .travelTicks(r.travelTicks())
            .hopDelayTicks(r.hopDelayTicks())
            .refreshTicks(r.refreshTicks())
            .lifetimeJitter(r.lifetimeJitter())
            .thicknessJitter(r.thicknessJitter())
            .burstCount(r.burstCount())
            .burstRadius(r.burstRadius())
            .arcLength(r.arcLength())
            .bloomEnabled(r.bloomEnabled())
            .bloomIntensity(r.bloomIntensity())
            .bloomSpread(r.bloomSpread())
            .edgeSharpness(r.edgeSharpness())
            .coreRatio(r.coreRatio())
            .additive(additive)
            .renderMode(renderMode)
            .build()));

    /** Inner core RGB color (24-bit {@code 0xRRGGBB} or ARGB). */
    @Builder.Default private final int coreColor = 0xFFFFFF;
    /** Outer halo RGB color (24-bit {@code 0xRRGGBB} or ARGB). */
    @Builder.Default private final int outerColor = 0x38D6FF;

    /** Base half-width of the lightning ribbon in world blocks. */
    @Builder.Default private final float thickness = 0.085F;
    /** Perpendicular midpoint displacement ratio relative to segment length. */
    @Builder.Default private final float jaggedness = 0.35F;
    /** Number of recursive midpoint-displacement subdivisions ({@code 1..6}). */
    @Builder.Default private final int subdivisions = 4;
    /** Chaikin corner-cutting passes ({@code 0} = sharp classic lightning, {@code 1..2} = sleek plasma arcs). */
    @Builder.Default private final int smoothingIterations = 0;

    /** Probability ({@code 0..1}) of spawning a secondary branch at each midpoint. */
    @Builder.Default private final float branchChance = 0.35F;
    /** Maximum recursive branch depth. */
    @Builder.Default private final int maxBranchDepth = 2;
    /** Length multiplier applied to child branches. */
    @Builder.Default private final float branchLengthScale = 0.45F;
    /** Thickness multiplier applied to child branches. */
    @Builder.Default private final float branchThicknessScale = 0.55F;

    /** Fraction of the bolt tapered at the start ({@code 0..0.5}). */
    @Builder.Default private final float startTaper = 0.10F;
    /** Fraction of the bolt tapered at the end ({@code 0..0.5}). */
    @Builder.Default private final float endTaper = 0.14F;

    /** Total lifetime of each bolt/arc in ticks. */
    @Builder.Default private final int durationTicks = 6;
    /** Animation and fade behavior over {@code durationTicks}. */
    @Builder.Default private final LightningFadeMode fadeMode = LightningFadeMode.SHRINK_AND_FADE;
    /** Number of ticks at the end of {@code durationTicks} spent fading/shrinking. */
    @Builder.Default private final int fadeOutTicks = 4;
    /** Number of ticks spent traveling from start to end in {@link LightningFadeMode#TRAVEL_AND_FADE}. */
    @Builder.Default private final int travelTicks = 2;
    /** Delay in ticks between consecutive hops in a chain lightning sequence. */
    @Builder.Default private final int hopDelayTicks = 1;
    /** How often (in ticks) a bolt regenerates its procedural jitter ({@code 0} = static shape). */
    @Builder.Default private final int refreshTicks = 2;
    /** Randomizes each burst arc's lifetime by {@code ±lifetimeJitter}. */
    @Builder.Default private final float lifetimeJitter = 0.0F;
    /** Randomizes each burst arc's thickness by {@code ±thicknessJitter}. */
    @Builder.Default private final float thicknessJitter = 0.0F;

    /** Number of arcs spawned in a single one-shot {@code BURST} or {@code AREA} call. */
    @Builder.Default private final int burstCount = 6;
    /** Search radius (in blocks) for snapping arcs onto nearby mobs &amp; solid blocks. */
    @Builder.Default private final float burstRadius = 3.0F;
    /** Fallback arc length in blocks when no nearby mob or block is in range. */
    @Builder.Default private final float arcLength = 1.1F;

    /** Whether to render an HDR bloom pass using {@code Shaders.BLOOM}. */
    @Builder.Default private final boolean bloomEnabled = true;
    /** Normalized HDR bloom intensity ({@code 0..1+}). */
    @Builder.Default private final float bloomIntensity = 0.70F;
    /** Bloom spread multiplier. */
    @Builder.Default private final float bloomSpread = 1.0F;
    /** Analytical cross-section falloff exponent (higher = crisper core). */
    @Builder.Default private final float edgeSharpness = 2.2F;
    /** Edge-to-core ratio ({@code 0..1}): {@code 0.0} = pure edge color, {@code 1.0} = pure core color. */
    @Builder.Default private final float coreRatio = 0.42F;
    /** Whether the core pass uses additive blending ({@code true}) or translucent alpha blending ({@code false}, for dark/black cores). */
    @Builder.Default private final boolean additive = true;
    /** Geometry rendering mode ({@link LightningRenderMode#BILLBOARD_2D} or {@link LightningRenderMode#CUBOID_3D}). */
    @Builder.Default private final LightningRenderMode renderMode = LightningRenderMode.BILLBOARD_2D;

    /**
     * Creates a {@link LightningConfig} initialized from a {@link LightningStyle} preset.
     *
     * @param style the preset style
     * @return a configured {@link LightningConfig}
     */
    public static LightningConfig fromStyle(LightningStyle style) {
        return builderFromStyle(style).build();
    }

    /**
     * Returns a pre-populated {@link LightningConfigBuilder} from a {@link LightningStyle} preset
     * so callers can customize individual fields fluently.
     *
     * @param style the preset style
     * @return a pre-configured builder
     */
    public static LightningConfigBuilder builderFromStyle(LightningStyle style) {
        return LightningConfig.builder()
                .coreColor(style.getCoreColor())
                .outerColor(style.getOuterColor())
                .thickness(style.getThickness())
                .jaggedness(style.getJaggedness())
                .smoothingIterations(style.getSmoothingIterations())
                .branchChance(style.getBranchChance())
                .bloomIntensity(style.getBloomIntensity());
    }

    /**
     * Parses a {@link LightningConfig} from an SNBT {@link CompoundTag}, optionally starting from a
     * {@code style} preset and overriding any specified parameters (with {@link GLCodecs#UNIVERSAL_COLOR_CODEC} support).
     */
    public static DataResult<LightningConfig> fromTag(CompoundTag tag) {
        LightningConfigBuilder builder = LightningConfig.builder();
        if (tag.contains("style", Tag.TAG_STRING)) {
            String rawStyle = tag.getString("style");
            try {
                builder = builderFromStyle(LightningStyle.valueOf(rawStyle.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown lightning style: " + rawStyle);
            }
        }

        if (tag.contains("core_color")) {
            var res = GLCodecs.UNIVERSAL_COLOR_CODEC.parse(NbtOps.INSTANCE, tag.get("core_color"));
            if (res.error().isPresent()) {
                return DataResult.error(() -> "Invalid core_color: " + res.error().get().message());
            }
            res.result().ifPresent(builder::coreColor);
        }
        if (tag.contains("outer_color")) {
            var res = GLCodecs.UNIVERSAL_COLOR_CODEC.parse(NbtOps.INSTANCE, tag.get("outer_color"));
            if (res.error().isPresent()) {
                return DataResult.error(() -> "Invalid outer_color: " + res.error().get().message());
            }
            res.result().ifPresent(builder::outerColor);
        }

        if (tag.contains("thickness", Tag.TAG_ANY_NUMERIC)) builder.thickness(tag.getFloat("thickness"));
        if (tag.contains("jaggedness", Tag.TAG_ANY_NUMERIC)) builder.jaggedness(tag.getFloat("jaggedness"));
        else if (tag.contains("erraticness", Tag.TAG_ANY_NUMERIC)) builder.jaggedness(tag.getFloat("erraticness"));

        if (tag.contains("subdivisions", Tag.TAG_ANY_NUMERIC)) builder.subdivisions(tag.getInt("subdivisions"));
        if (tag.contains("smoothing_iterations", Tag.TAG_ANY_NUMERIC)) builder.smoothingIterations(tag.getInt("smoothing_iterations"));
        else if (tag.contains("smoothing", Tag.TAG_ANY_NUMERIC)) builder.smoothingIterations(tag.getInt("smoothing"));

        if (tag.contains("branch_chance", Tag.TAG_ANY_NUMERIC)) builder.branchChance(tag.getFloat("branch_chance"));
        else if (tag.contains("branching", Tag.TAG_ANY_NUMERIC)) builder.branchChance(tag.getFloat("branching"));

        if (tag.contains("max_branch_depth", Tag.TAG_ANY_NUMERIC)) builder.maxBranchDepth(tag.getInt("max_branch_depth"));
        if (tag.contains("branch_length_scale", Tag.TAG_ANY_NUMERIC)) builder.branchLengthScale(tag.getFloat("branch_length_scale"));
        if (tag.contains("branch_thickness_scale", Tag.TAG_ANY_NUMERIC)) builder.branchThicknessScale(tag.getFloat("branch_thickness_scale"));
        if (tag.contains("start_taper", Tag.TAG_ANY_NUMERIC)) builder.startTaper(tag.getFloat("start_taper"));
        if (tag.contains("end_taper", Tag.TAG_ANY_NUMERIC)) builder.endTaper(tag.getFloat("end_taper"));

        if (tag.contains("duration_ticks", Tag.TAG_ANY_NUMERIC)) builder.durationTicks(tag.getInt("duration_ticks"));

        if (tag.contains("fade_mode", Tag.TAG_STRING)) {
            var res = FADE_MODE_CODEC.parse(NbtOps.INSTANCE, tag.get("fade_mode"));
            if (res.error().isPresent()) return DataResult.error(() -> res.error().get().message());
            res.result().ifPresent(builder::fadeMode);
        }
        if (tag.contains("fade_out_ticks", Tag.TAG_ANY_NUMERIC)) builder.fadeOutTicks(tag.getInt("fade_out_ticks"));
        if (tag.contains("travel_ticks", Tag.TAG_ANY_NUMERIC)) builder.travelTicks(tag.getInt("travel_ticks"));
        if (tag.contains("hop_delay_ticks", Tag.TAG_ANY_NUMERIC)) builder.hopDelayTicks(tag.getInt("hop_delay_ticks"));
        if (tag.contains("refresh_ticks", Tag.TAG_ANY_NUMERIC)) builder.refreshTicks(tag.getInt("refresh_ticks"));
        if (tag.contains("lifetime_jitter", Tag.TAG_ANY_NUMERIC)) builder.lifetimeJitter(tag.getFloat("lifetime_jitter"));
        if (tag.contains("thickness_jitter", Tag.TAG_ANY_NUMERIC)) builder.thicknessJitter(tag.getFloat("thickness_jitter"));

        if (tag.contains("burst_count", Tag.TAG_ANY_NUMERIC)) builder.burstCount(tag.getInt("burst_count"));
        if (tag.contains("burst_radius", Tag.TAG_ANY_NUMERIC)) builder.burstRadius(tag.getFloat("burst_radius"));
        if (tag.contains("arc_length", Tag.TAG_ANY_NUMERIC)) builder.arcLength(tag.getFloat("arc_length"));

        if (tag.contains("bloom_intensity", Tag.TAG_ANY_NUMERIC)) {
            float bi = tag.getFloat("bloom_intensity");
            builder.bloomIntensity(bi);
            if (!tag.contains("bloom_enabled")) {
                builder.bloomEnabled(bi > 0.0F);
            }
        }
        if (tag.contains("bloom_enabled", Tag.TAG_ANY_NUMERIC)) builder.bloomEnabled(tag.getBoolean("bloom_enabled"));
        if (tag.contains("bloom_spread", Tag.TAG_ANY_NUMERIC)) builder.bloomSpread(tag.getFloat("bloom_spread"));
        if (tag.contains("edge_sharpness", Tag.TAG_ANY_NUMERIC)) builder.edgeSharpness(tag.getFloat("edge_sharpness"));
        if (tag.contains("core_ratio", Tag.TAG_ANY_NUMERIC)) builder.coreRatio(tag.getFloat("core_ratio"));
        else if (tag.contains("edge_to_core_ratio", Tag.TAG_ANY_NUMERIC)) builder.coreRatio(tag.getFloat("edge_to_core_ratio"));
        if (tag.contains("additive", Tag.TAG_ANY_NUMERIC)) builder.additive(tag.getBoolean("additive"));
        else if (tag.contains("blend_mode", Tag.TAG_STRING)) {
            String mode = tag.getString("blend_mode").toLowerCase(Locale.ROOT);
            builder.additive(!"translucent".equals(mode));
        }
        if (tag.contains("render_mode", Tag.TAG_STRING)) {
            var res = RENDER_MODE_CODEC.parse(NbtOps.INSTANCE, tag.get("render_mode"));
            if (res.error().isPresent()) return DataResult.error(() -> res.error().get().message());
            res.result().ifPresent(builder::renderMode);
        }

        return DataResult.success(builder.build());
    }
}
