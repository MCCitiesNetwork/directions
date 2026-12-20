package com.minecraftcitiesnetwork.directions.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import com.minecraftcitiesnetwork.directions.DirectionsPlugin;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

public final class GpsBrigadierRegistrar {
    private final DirectionsPlugin plugin;
    private final GpsCommand command;

    public GpsBrigadierRegistrar(@NotNull DirectionsPlugin plugin, @NotNull GpsCommand command) {
        this.plugin = plugin;
        this.command = command;
    }

    public void register() {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("gps")
                    .executes(this::sendUsage)
                    .then(Commands.literal("stop")
                            .requires(source -> source.getSender().hasPermission("gps.use"))
                            .executes(this::stop))
                    // For /compass too, so not only with gps.use. Without gps.autopilot, the service says why not.
                    .then(Commands.literal("auto")
                            .requires(source -> source.getSender().hasPermission("gps.autopilot")
                                    || source.getSender().hasPermission("gps.use"))
                            .executes(context -> asPlayer(context, command::toggleAutopilot))
                            // What the buttons in chat run.
                            .then(Commands.literal("on").executes(context -> asPlayer(context, command::startAutopilot))))
                    .then(Commands.argument("region", StringArgumentType.word())
                            .requires(source -> source.getSender().hasPermission("gps.use"))
                            .suggests((context, builder) -> {
                                CommandSender sender = context.getSource().getSender();
                                if (sender instanceof Player player) {
                                    for (String id : command.suggestions().regionSuggestions(player, builder.getRemainingLowerCase())) {
                                        builder.suggest(id);
                                    }
                                }
                                return builder.buildFuture();
                            })
                            .executes(this::startRegion));

            event.registrar().register(root.build(), "Direct arrow navigation to a WorldGuard region");
        });
    }

    private int sendUsage(@NotNull CommandContext<CommandSourceStack> context) {
        command.sendUsage(context.getSource().getSender());
        return Command.SINGLE_SUCCESS;
    }

    private int startRegion(@NotNull CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!(sender instanceof Player player)) {
            command.sendOnlyPlayer(sender);
            return Command.SINGLE_SUCCESS;
        }
        String region = StringArgumentType.getString(context, "region");
        command.start(player, region);
        return Command.SINGLE_SUCCESS;
    }

    private int asPlayer(@NotNull CommandContext<CommandSourceStack> context, @NotNull Consumer<Player> run) {
        CommandSender sender = context.getSource().getSender();
        if (!(sender instanceof Player player)) {
            command.sendOnlyPlayer(sender);
            return Command.SINGLE_SUCCESS;
        }
        run.accept(player);
        return Command.SINGLE_SUCCESS;
    }

    private int stop(@NotNull CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!(sender instanceof Player player)) {
            command.sendOnlyPlayer(sender);
            return Command.SINGLE_SUCCESS;
        }
        command.stop(player);
        return Command.SINGLE_SUCCESS;
    }
}
