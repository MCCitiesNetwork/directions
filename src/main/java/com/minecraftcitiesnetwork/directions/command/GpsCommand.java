package com.minecraftcitiesnetwork.directions.command;

import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.navigation.NavigationService;
import com.minecraftcitiesnetwork.directions.navigation.TripService;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.jetbrains.annotations.NotNull;

/** {@code /gps}: straight to a region, on foot, by road or on autopilot. */
@SuppressWarnings("UnstableApiUsage")
public final class GpsCommand {
    public static final String DESCRIPTION = "Direct arrow navigation to a WorldGuard region";
    public static final String PERMISSION = "directions.command.gps";
    /** Checked again by {@link NavigationService} when autopilot is asked for, so that it can say why not. */
    public static final String AUTOPILOT_PERMISSION = NavigationService.AUTOPILOT_PERMISSION;

    private static final String REGION_ARGUMENT = "region";

    private GpsCommand() {
    }

    public static @NotNull LiteralCommandNode<CommandSourceStack> create(@NotNull TripService trips,
            @NotNull NavigationService navigation, @NotNull TripReplies replies, @NotNull MessageContainer messages) {
        return Commands.literal("gps")
                .executes(context -> CommandSupport.reply(context, messages, MessageKeys.GPS_USAGE))
                .then(Commands.literal("stop")
                        .requires(CommandSupport.permitted(PERMISSION))
                        .executes(context -> CommandSupport.stop(context, navigation, messages, MessageKeys.GPS_STOPPED)))
                // For /compass too, so not only with the permission for /gps. Without the one for autopilot,
                // the service says why not.
                .then(Commands.literal("auto")
                        .requires(CommandSupport.permitted(AUTOPILOT_PERMISSION).or(CommandSupport.permitted(PERMISSION)))
                        .executes(context -> CommandSupport.asPlayer(context, messages, navigation::toggleAutopilot))
                        // What the buttons in chat run.
                        .then(Commands.literal("on").executes(context ->
                                CommandSupport.asPlayer(context, messages, navigation::requestAutopilot))))
                .then(Commands.argument(REGION_ARGUMENT, StringArgumentType.word())
                        .requires(CommandSupport.permitted(PERMISSION))
                        .suggests(CommandSupport::suggestRegions)
                        .executes(context -> CommandSupport.asPlayer(context, messages, player -> replies.direct(player,
                                trips.direct(player, StringArgumentType.getString(context, REGION_ARGUMENT))))))
                .build();
    }
}
