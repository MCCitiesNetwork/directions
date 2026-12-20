package com.minecraftcitiesnetwork.directions.command;

import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.navigation.NavigationService;
import com.minecraftcitiesnetwork.directions.navigation.TripService;
import com.minecraftcitiesnetwork.directions.navigation.Waypoint;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.function.BiConsumer;

/** {@code /compass}: to coordinates, straight there or by bus and train. */
@SuppressWarnings("UnstableApiUsage")
public final class CompassCommand {
    public static final String DESCRIPTION = "Navigation to coordinates, direct or via transit";
    public static final String PERMISSION = "directions.command.compass";

    private static final String X_ARGUMENT = "x";
    private static final String Y_ARGUMENT = "y";
    private static final String Z_ARGUMENT = "z";

    private CompassCommand() {
    }

    public static @NotNull LiteralCommandNode<CommandSourceStack> create(@NotNull TripService trips,
            @NotNull NavigationService navigation, @NotNull TripReplies replies, @NotNull MessageContainer messages) {
        return Commands.literal("compass")
                .executes(context -> CommandSupport.reply(context, messages, MessageKeys.COMPASS_USAGE))
                .then(Commands.literal("stop")
                        .requires(CommandSupport.permitted(PERMISSION))
                        .executes(context -> CommandSupport.stop(context, navigation, messages, MessageKeys.COMPASS_STOPPED)))
                .then(coordinates(messages, (player, place) -> replies.direct(player, trips.direct(player, place))))
                .then(Commands.literal("transit")
                        .requires(CommandSupport.permitted(PERMISSION))
                        .then(coordinates(messages,
                                (player, place) -> replies.byTransit(player, trips.byTransit(player, place)))))
                .build();
    }

    /** {@code <x> <z>} or {@code <x> <y> <z>}. */
    private static @NotNull ArgumentBuilder<CommandSourceStack, ?> coordinates(@NotNull MessageContainer messages,
            @NotNull BiConsumer<Player, Waypoint.Coordinates> start) {
        return Commands.argument(X_ARGUMENT, DoubleArgumentType.doubleArg())
                .requires(CommandSupport.permitted(PERMISSION))
                .then(Commands.argument(Z_ARGUMENT, DoubleArgumentType.doubleArg())
                        .executes(context -> CommandSupport.asPlayer(context, messages, player -> start.accept(player,
                                new Waypoint.Coordinates(number(context, X_ARGUMENT), player.getLocation().getY(),
                                        number(context, Z_ARGUMENT), false)))))
                .then(Commands.argument(Y_ARGUMENT, DoubleArgumentType.doubleArg())
                        .then(Commands.argument(Z_ARGUMENT, DoubleArgumentType.doubleArg())
                                .executes(context -> CommandSupport.asPlayer(context, messages, player -> start.accept(player,
                                        new Waypoint.Coordinates(number(context, X_ARGUMENT), number(context, Y_ARGUMENT),
                                                number(context, Z_ARGUMENT), true))))));
    }

    private static double number(@NotNull CommandContext<CommandSourceStack> context, @NotNull String argument) {
        return DoubleArgumentType.getDouble(context, argument);
    }
}
