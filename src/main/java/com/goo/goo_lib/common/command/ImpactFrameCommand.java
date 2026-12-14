package com.goo.goo_lib.common.command;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.network.clientbound.ImpactFramePayload;
import com.goo.goo_lib.util.impactframe.ImpactFrameStyle;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

@EventBusSubscriber(modid = GooLib.MOD_ID)
public class ImpactFrameCommand {

    private static final SuggestionProvider<CommandSourceStack> STYLE_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(
                    Arrays.stream(ImpactFrameStyle.values()).map(s -> s.name().toLowerCase(Locale.ROOT)),
                    builder
            );

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("impactframe")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> executeImpactFrame(
                                ctx.getSource(),
                                List.of(ctx.getSource().getPlayerOrException()),
                                6, ImpactFrameStyle.CLASSIC_CLASH, 3, true, 0.85F, 0.03F
                        ))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> executeImpactFrame(
                                        ctx.getSource(),
                                        EntityArgument.getPlayers(ctx, "targets"),
                                        6, ImpactFrameStyle.CLASSIC_CLASH, 3, true, 0.85F, 0.03F
                                ))
                                .then(Commands.argument("durationTicks", IntegerArgumentType.integer(1, 200))
                                        .executes(ctx -> executeImpactFrame(
                                                ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                ImpactFrameStyle.CLASSIC_CLASH, 3, true, 0.85F, 0.03F
                                        ))
                                        .then(Commands.argument("style", StringArgumentType.word())
                                                .suggests(STYLE_SUGGESTIONS)
                                                .executes(ctx -> executeImpactFrame(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayers(ctx, "targets"),
                                                        IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                        ImpactFrameStyle.byName(StringArgumentType.getString(ctx, "style")),
                                                        3, true, 0.85F, 0.03F
                                                ))
                                                .then(Commands.argument("freezeTicks", IntegerArgumentType.integer(0, 200))
                                                        .executes(ctx -> executeImpactFrame(
                                                                ctx.getSource(),
                                                                EntityArgument.getPlayers(ctx, "targets"),
                                                                IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                                ImpactFrameStyle.byName(StringArgumentType.getString(ctx, "style")),
                                                                IntegerArgumentType.getInteger(ctx, "freezeTicks"),
                                                                true, 0.85F, 0.03F
                                                        ))
                                                        .then(Commands.argument("starEnabled", BoolArgumentType.bool())
                                                                .executes(ctx -> executeImpactFrame(
                                                                        ctx.getSource(),
                                                                        EntityArgument.getPlayers(ctx, "targets"),
                                                                        IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                                        ImpactFrameStyle.byName(StringArgumentType.getString(ctx, "style")),
                                                                        IntegerArgumentType.getInteger(ctx, "freezeTicks"),
                                                                        BoolArgumentType.getBool(ctx, "starEnabled"),
                                                                        0.85F, 0.03F
                                                                ))
                                                                .then(Commands.argument("speedLinesIntensity", FloatArgumentType.floatArg(0.0F, 2.0F))
                                                                        .executes(ctx -> executeImpactFrame(
                                                                                ctx.getSource(),
                                                                                EntityArgument.getPlayers(ctx, "targets"),
                                                                                IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                                                ImpactFrameStyle.byName(StringArgumentType.getString(ctx, "style")),
                                                                                IntegerArgumentType.getInteger(ctx, "freezeTicks"),
                                                                                BoolArgumentType.getBool(ctx, "starEnabled"),
                                                                                FloatArgumentType.getFloat(ctx, "speedLinesIntensity"),
                                                                                0.03F
                                                                        ))
                                                                        .then(Commands.argument("radialZoom", FloatArgumentType.floatArg(0.0F, 0.5F))
                                                                                .executes(ctx -> executeImpactFrame(
                                                                                        ctx.getSource(),
                                                                                        EntityArgument.getPlayers(ctx, "targets"),
                                                                                        IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                                                        ImpactFrameStyle.byName(StringArgumentType.getString(ctx, "style")),
                                                                                        IntegerArgumentType.getInteger(ctx, "freezeTicks"),
                                                                                        BoolArgumentType.getBool(ctx, "starEnabled"),
                                                                                        FloatArgumentType.getFloat(ctx, "speedLinesIntensity"),
                                                                                        FloatArgumentType.getFloat(ctx, "radialZoom")
                                                                                ))
                                                                        )
                                                                )
                                                        )
                                                )
                                        )
                                )
                        )
        );
    }

    private static int executeImpactFrame(
            CommandSourceStack source,
            Collection<ServerPlayer> targets,
            int durationTicks,
            ImpactFrameStyle style,
            int freezeTicks,
            boolean starEnabled,
            float speedLinesIntensity,
            float radialZoom
    ) {
        ImpactFramePayload payload = new ImpactFramePayload(
                durationTicks,
                freezeTicks,
                style,
                0.45F,
                1.0F,
                starEnabled,
                0.35F,
                speedLinesIntensity,
                radialZoom,
                0x000000,
                0xFFFFFF,
                10.0F,
                -14.0F,
                1.6F,
                null,
                0.0
        );

        for (ServerPlayer player : targets) {
            PacketDistributor.sendToPlayer(player, payload);
        }

        source.sendSuccess(
                () -> Component.literal("Triggered impact frame on " + targets.size()
                        + " player(s) (duration=" + durationTicks + "t, style=" + style.name().toLowerCase(Locale.ROOT)
                        + ", freeze=" + freezeTicks + "t, star=" + starEnabled + ")"),
                true
        );
        return targets.size();
    }
}
