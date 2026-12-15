package com.goo.goo_lib.common.command;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.util.lightning.LightningConfig;
import com.goo.goo_lib.util.lightning.LightningStyle;
import com.goo.goo_lib.util.lightning.LightningUtil;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.CompoundTagArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * In-game test command for spawning lightning bolts, multi-hop chains, one-shot bursts,
 * and static areas using either {@code preset <style> ...} or {@code custom <snbt>}.
 *
 * <h3>Command Syntax</h3>
 * <ul>
 *   <li>{@code /lightning point <start> <end> [preset <style> [durationTicks] [fadeOutTicks] [bloomIntensity] | custom <snbt>]}</li>
 *   <li>{@code /lightning chain <targets> [preset <style> [durationTicks] [fadeOutTicks] [bloomIntensity] | custom <snbt>]}</li>
 *   <li>{@code /lightning burst <targets> [preset <style> [durationTicks] [fadeOutTicks] [bloomIntensity] | custom <snbt>]}</li>
 *   <li>{@code /lightning area <center> <radius> [preset <style> [durationTicks] [fadeOutTicks] [bloomIntensity] | custom <snbt>]}</li>
 * </ul>
 *
 * <h3>Examples</h3>
 * <ul>
 *   <li>{@code /lightning burst Dev custom {style:"static_spark",burst_count:10,burst_radius:4.5f,duration_ticks:8,fade_out_ticks:4,bloom_intensity:0.85f}}</li>
 *   <li>{@code /lightning point ~ ~1 ~ ~8 ~2 ~ custom {render_mode:"3d",core_color:"#FFFFFF",outer_color:"#38D6FF",core_ratio:0.55f,thickness:0.09f,duration_ticks:14,fade_out_ticks:6,bloom_intensity:0.85f}}</li>
 *   <li>{@code /lightning chain @e[type=!player,limit=5,sort=nearest] preset electric_blue 12 4 0.8}</li>
 * </ul>
 *
 * @see LightningConfig
 */
@EventBusSubscriber(modid = GooLib.MOD_ID)
public class LightningCommand {

    @FunctionalInterface
    private interface ConfigConsumer {
        int apply(CommandContext<CommandSourceStack> ctx, LightningConfig config) throws com.mojang.brigadier.exceptions.CommandSyntaxException;
    }

    private static final SuggestionProvider<CommandSourceStack> STYLE_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(
                    Arrays.stream(LightningStyle.values()).map(s -> s.name().toLowerCase(Locale.ROOT)),
                    builder
            );

    private static final SuggestionProvider<CommandSourceStack> CUSTOM_SNBT_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(List.of(
                    "{style:\"electric_blue\",thickness:0.12f,jaggedness:0.45f,branching:0.5f,duration_ticks:12,fade_out_ticks:6,bloom_intensity:0.85f}",
                    "{render_mode:\"3d\",core_color:\"#000000\",outer_color:\"#FF0000\",blend_mode:\"translucent\",core_ratio:0.65f,thickness:0.09f,burst_count:10,burst_radius:5.0f,duration_ticks:12,fade_out_ticks:5,bloom_intensity:0.85f}",
                    "{style:\"static_spark\",burst_count:12,burst_radius:4.0f,duration_ticks:8,fade_out_ticks:4,lifetime_jitter:0.35f,thickness_jitter:0.3f,bloom_intensity:0.75f}"
            ), builder);

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("lightning")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("point")
                                .then(Commands.argument("start", Vec3Argument.vec3())
                                        .then(withConfigModes(
                                                Commands.argument("end", Vec3Argument.vec3()),
                                                LightningStyle.ELECTRIC_BLUE, 8, 4,
                                                (ctx, cfg) -> executePoint(
                                                        ctx.getSource(),
                                                        Vec3Argument.getVec3(ctx, "start"),
                                                        Vec3Argument.getVec3(ctx, "end"),
                                                        cfg
                                                )
                                        ))))
                        .then(Commands.literal("chain")
                                .then(withConfigModes(
                                        Commands.argument("targets", EntityArgument.entities()),
                                        LightningStyle.ELECTRIC_BLUE, 10, 4,
                                        (ctx, cfg) -> executeChain(
                                                ctx.getSource(),
                                                EntityArgument.getEntities(ctx, "targets"),
                                                cfg
                                        )
                                )))
                        .then(Commands.literal("burst")
                                .then(withConfigModes(
                                        Commands.argument("targets", EntityArgument.entities()),
                                        LightningStyle.STATIC_SPARK, 8, 4,
                                        (ctx, cfg) -> executeBurst(
                                                ctx.getSource(),
                                                EntityArgument.getEntities(ctx, "targets"),
                                                cfg
                                        )
                                )))
                        .then(Commands.literal("area")
                                .then(Commands.argument("center", Vec3Argument.vec3())
                                        .then(withConfigModes(
                                                Commands.argument("radius", FloatArgumentType.floatArg(0.5F, 32.0F)),
                                                LightningStyle.STATIC_SPARK, 8, 4,
                                                (ctx, cfg) -> executeArea(
                                                        ctx.getSource(),
                                                        Vec3Argument.getVec3(ctx, "center"),
                                                        FloatArgumentType.getFloat(ctx, "radius"),
                                                        cfg
                                                )
                                        ))))
        );
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T withConfigModes(
            T parent,
            LightningStyle defaultStyle,
            int defaultDurationTicks,
            int defaultFadeOutTicks,
            ConfigConsumer executor
    ) {
        return parent
                .executes(ctx -> executor.apply(
                        ctx,
                        LightningConfig.builderFromStyle(defaultStyle)
                                .durationTicks(defaultDurationTicks)
                                .fadeOutTicks(defaultFadeOutTicks)
                                .build()
                ))
                .then(Commands.literal("preset")
                        .then(Commands.argument("style", StringArgumentType.word())
                                .suggests(STYLE_SUGGESTIONS)
                                .executes(ctx -> executor.apply(
                                        ctx,
                                        LightningConfig.builderFromStyle(parseStyle(StringArgumentType.getString(ctx, "style"), defaultStyle))
                                                .durationTicks(defaultDurationTicks)
                                                .fadeOutTicks(defaultFadeOutTicks)
                                                .build()
                                ))
                                .then(Commands.argument("durationTicks", IntegerArgumentType.integer(1, 2400))
                                        .executes(ctx -> executor.apply(
                                                ctx,
                                                LightningConfig.builderFromStyle(parseStyle(StringArgumentType.getString(ctx, "style"), defaultStyle))
                                                        .durationTicks(IntegerArgumentType.getInteger(ctx, "durationTicks"))
                                                        .fadeOutTicks(defaultFadeOutTicks)
                                                        .build()
                                        ))
                                        .then(Commands.argument("fadeOutTicks", IntegerArgumentType.integer(0, 200))
                                                .executes(ctx -> executor.apply(
                                                        ctx,
                                                        LightningConfig.builderFromStyle(parseStyle(StringArgumentType.getString(ctx, "style"), defaultStyle))
                                                                .durationTicks(IntegerArgumentType.getInteger(ctx, "durationTicks"))
                                                                .fadeOutTicks(IntegerArgumentType.getInteger(ctx, "fadeOutTicks"))
                                                                .build()
                                                ))
                                                .then(Commands.argument("bloomIntensity", FloatArgumentType.floatArg(0.0F, 2.0F))
                                                        .executes(ctx -> {
                                                            float bloom = FloatArgumentType.getFloat(ctx, "bloomIntensity");
                                                            return executor.apply(
                                                                    ctx,
                                                                    LightningConfig.builderFromStyle(parseStyle(StringArgumentType.getString(ctx, "style"), defaultStyle))
                                                                            .durationTicks(IntegerArgumentType.getInteger(ctx, "durationTicks"))
                                                                            .fadeOutTicks(IntegerArgumentType.getInteger(ctx, "fadeOutTicks"))
                                                                            .bloomEnabled(bloom > 0.0F)
                                                                            .bloomIntensity(bloom)
                                                                            .build()
                                                            );
                                                        }))))))
                .then(Commands.literal("custom")
                        .then(Commands.argument("config", CompoundTagArgument.compoundTag())
                                .suggests(CUSTOM_SNBT_SUGGESTIONS)
                                .executes(ctx -> {
                                    CompoundTag tag = CompoundTagArgument.getCompoundTag(ctx, "config");
                                    var result = LightningConfig.fromTag(tag);
                                    if (result.error().isPresent()) {
                                        ctx.getSource().sendFailure(Component.literal("Invalid lightning config: " + result.error().get().message()));
                                        return 0;
                                    }
                                    return executor.apply(ctx, result.result().orElseThrow());
                                })));
    }

    private static int executePoint(CommandSourceStack source, Vec3 start, Vec3 end, LightningConfig config) {
        LightningUtil.sendPointToPoint(source.getLevel(), start, end, config);
        source.sendSuccess(() -> Component.literal("Spawned point-to-point lightning"), false);
        return 1;
    }

    private static int executeChain(CommandSourceStack source, Collection<? extends Entity> targets, LightningConfig config) {
        if (targets.size() < 2) {
            source.sendFailure(Component.literal("Chain lightning requires at least 2 target entities."));
            return 0;
        }
        List<Entity> ordered = new ArrayList<>(targets);
        LightningUtil.sendEntityChain(source.getLevel(), ordered, config);
        source.sendSuccess(() -> Component.literal("Spawned chain lightning across " + ordered.size() + " entities"), false);
        return ordered.size();
    }

    private static int executeBurst(CommandSourceStack source, Collection<? extends Entity> targets, LightningConfig config) {
        for (Entity target : targets) {
            LightningUtil.sendBurst(source.getLevel(), target, config);
        }
        source.sendSuccess(() -> Component.literal("Fired lightning burst (" + config.getBurstCount() + " arcs) on " + targets.size() + " entity(s)"), false);
        return targets.size();
    }

    private static int executeArea(CommandSourceStack source, Vec3 center, float radius, LightningConfig config) {
        LightningUtil.sendArea(source.getLevel(), center, radius, config);
        source.sendSuccess(() -> Component.literal("Fired lightning area burst (" + config.getBurstCount() + " arcs)"), false);
        return 1;
    }

    private static LightningStyle parseStyle(String raw, LightningStyle fallback) {
        try {
            return LightningStyle.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
