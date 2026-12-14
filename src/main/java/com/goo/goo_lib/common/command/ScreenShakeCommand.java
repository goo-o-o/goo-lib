package com.goo.goo_lib.common.command;

import com.goo.goo_lib.common.GooLib;
import com.goo.goo_lib.common.network.clientbound.ScreenShakePayload;
import com.goo.goo_lib.util.Easing;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collection;
import java.util.List;

@EventBusSubscriber(modid = GooLib.MOD_ID)
public class ScreenShakeCommand {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("screenshake")
                        .requires(source -> source.hasPermission(2))
                        // /screenshake (defaults: executing player, 40 ticks, 1.0 intensity, 1.0 speed, motionBlur=true)
                        .executes(ctx -> executeShake(
                                ctx.getSource(),
                                List.of(ctx.getSource().getPlayerOrException()),
                                40, 1.0F, 1.0F, true
                        ))
                        // /screenshake <targets> ...
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> executeShake(
                                        ctx.getSource(),
                                        EntityArgument.getPlayers(ctx, "targets"),
                                        40, 1.0F, 1.0F, true
                                ))
                                .then(Commands.argument("durationTicks", IntegerArgumentType.integer(1, 2400))
                                        .executes(ctx -> executeShake(
                                                ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                1.0F, 1.0F, true
                                        ))
                                        .then(Commands.argument("intensity", FloatArgumentType.floatArg(0.0F, 50.0F))
                                                .executes(ctx -> executeShake(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayers(ctx, "targets"),
                                                        IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                        FloatArgumentType.getFloat(ctx, "intensity"),
                                                        1.0F, true
                                                ))
                                                .then(Commands.argument("speed", FloatArgumentType.floatArg(0.01F, 50.0F))
                                                        .executes(ctx -> executeShake(
                                                                ctx.getSource(),
                                                                EntityArgument.getPlayers(ctx, "targets"),
                                                                IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                                FloatArgumentType.getFloat(ctx, "intensity"),
                                                                FloatArgumentType.getFloat(ctx, "speed"),
                                                                true
                                                        ))
                                                        .then(Commands.argument("motionBlur", BoolArgumentType.bool())
                                                                .executes(ctx -> executeShake(
                                                                        ctx.getSource(),
                                                                        EntityArgument.getPlayers(ctx, "targets"),
                                                                        IntegerArgumentType.getInteger(ctx, "durationTicks"),
                                                                        FloatArgumentType.getFloat(ctx, "intensity"),
                                                                        FloatArgumentType.getFloat(ctx, "speed"),
                                                                        BoolArgumentType.getBool(ctx, "motionBlur")
                                                                ))
                                                        )
                                                )
                                        )
                                )
                        )
        );
    }

    private static int executeShake(
            CommandSourceStack source,
            Collection<ServerPlayer> targets,
            int durationTicks,
            float intensity,
            float speed,
            boolean motionBlur
    ) {
        int fadeTicks = Math.max(1, Math.min(10, durationTicks / 4));
        ScreenShakePayload payload = new ScreenShakePayload(
                "command",
                speed,
                durationTicks,
                fadeTicks,
                fadeTicks,
                Easing.EASE_OUT_QUAD,
                Easing.EASE_IN_QUAD,
                motionBlur,
                0.3F * intensity,
                0.3F * intensity,
                2.0F * intensity,
                2.0F * intensity,
                1.5F * intensity,
                null,
                0.0
        );

        for (ServerPlayer player : targets) {
            PacketDistributor.sendToPlayer(player, payload);
        }

        source.sendSuccess(
                () -> Component.literal("Triggered screen shake on " + targets.size()
                        + " player(s) (duration=" + durationTicks + "t, intensity=" + intensity + ", speed=" + speed + ")"),
                true
        );
        return targets.size();
    }
}
