package com.minecraftcitiesnetwork.directions.command;

import com.minecraftcitiesnetwork.directions.ReloadResult;
import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.Replies;
import com.minecraftcitiesnetwork.directions.i18n.StatLine;
import com.minecraftcitiesnetwork.directions.navigation.NavigationService;
import com.minecraftcitiesnetwork.directions.navigation.TripService;
import com.minecraftcitiesnetwork.directions.walk.bukkit.BuildStart;
import com.minecraftcitiesnetwork.directions.walk.bukkit.CoarseBuilder;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;

/** {@code /directions}: trips by bus and train, and what staff need to run the plugin. */
@SuppressWarnings("UnstableApiUsage")
public final class DirectionsCommand {
    public static final String DESCRIPTION = "Transit directions to WorldGuard regions";
    public static final String PERMISSION = "directions.command.directions";
    public static final String RELOAD_PERMISSION = "directions.command.reload";
    public static final String DEBUG_PERMISSION = "directions.command.debug";
    public static final String WALK_BUILD_PERMISSION = "directions.command.walk.build";

    private static final String REGION_ARGUMENT = "region";
    private static final String WORLD_ARGUMENT = "world";

    private DirectionsCommand() {
    }

    /**
     * @param reload     reads the files again; its future completes on any thread and never fails
     * @param stats      the lines of {@code /directions debug walk} for who asks
     * @param mainThread runs the replies to what was done on other threads
     */
    public static @NotNull LiteralCommandNode<CommandSourceStack> create(@NotNull TripService trips,
            @NotNull NavigationService navigation, @NotNull CoarseBuilder builder, @NotNull TripReplies replies,
            @NotNull MessageContainer messages, @NotNull Supplier<CompletableFuture<ReloadResult>> reload,
            @NotNull Function<CommandSender, List<StatLine>> stats, @NotNull Executor mainThread) {
        return Commands.literal("directions")
                .executes(context -> CommandSupport.reply(context, messages, MessageKeys.COMMAND_USAGE))
                .then(Commands.literal("stop")
                        .requires(CommandSupport.permitted(PERMISSION))
                        .executes(context -> CommandSupport.stop(context, navigation, messages, MessageKeys.COMMAND_STOPPED)))
                .then(Commands.literal("reload")
                        .requires(CommandSupport.permitted(RELOAD_PERMISSION))
                        .executes(context -> reload(context, reload, messages, mainThread)))
                .then(Commands.literal("debug")
                        .requires(CommandSupport.permitted(DEBUG_PERMISSION))
                        .then(Commands.literal("walk")
                                .executes(context -> debugWalk(context, stats, messages))))
                .then(Commands.literal("walk")
                        .requires(CommandSupport.permitted(WALK_BUILD_PERMISSION))
                        .then(Commands.literal("build")
                                .then(Commands.literal("stop")
                                        .executes(context -> CommandSupport.reply(context, messages, builder.stop()
                                                ? MessageKeys.WALK_BUILD_STOPPED : MessageKeys.WALK_BUILD_NONE)))
                                .then(Commands.argument(WORLD_ARGUMENT, StringArgumentType.word())
                                        .suggests((context, suggestions) -> suggestWorlds(suggestions))
                                        .executes(context -> build(context, builder, messages, mainThread)))))
                .then(Commands.argument(REGION_ARGUMENT, StringArgumentType.word())
                        .requires(CommandSupport.permitted(PERMISSION))
                        .suggests(CommandSupport::suggestRegions)
                        .executes(context -> CommandSupport.asPlayer(context, messages, player -> replies.byTransit(player,
                                trips.byTransit(player, StringArgumentType.getString(context, REGION_ARGUMENT))))))
                .build();
    }

    private static int reload(@NotNull CommandContext<CommandSourceStack> context,
            @NotNull Supplier<CompletableFuture<ReloadResult>> reload, @NotNull MessageContainer messages,
            @NotNull Executor mainThread) {
        CommandSender sender = context.getSource().getSender();
        reload.get().thenAcceptAsync(result -> sender.sendMessage(messages.messageFor(switch (result) {
            case ReloadResult.Reloaded __ -> MessageKeys.COMMAND_RELOADED;
            case ReloadResult.Failed __ -> MessageKeys.COMMAND_RELOAD_FAILED;
        })), mainThread);
        return Command.SINGLE_SUCCESS;
    }

    private static int debugWalk(@NotNull CommandContext<CommandSourceStack> context,
            @NotNull Function<CommandSender, List<StatLine>> stats, @NotNull MessageContainer messages) {
        CommandSender sender = context.getSource().getSender();
        for (StatLine line : stats.apply(sender)) {
            sender.sendMessage(Replies.stat(messages, line));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int build(@NotNull CommandContext<CommandSourceStack> context, @NotNull CoarseBuilder builder,
            @NotNull MessageContainer messages, @NotNull Executor mainThread) {
        CommandSender sender = context.getSource().getSender();
        String typed = StringArgumentType.getString(context, WORLD_ARGUMENT);
        World world = Bukkit.getWorld(typed);
        if (world == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.WALK_BUILD_NO_WORLD, MessageContainer.value("world", typed)));
            return Command.SINGLE_SUCCESS;
        }
        String name = world.getName();
        builder.start(world, sender).thenAcceptAsync(result -> sender.sendMessage(switch (result) {
            case BuildStart.Started started -> messages.messageFor(
                    started.chunks() == 1 ? MessageKeys.WALK_BUILD_STARTED_ONE : MessageKeys.WALK_BUILD_STARTED,
                    MessageContainer.value("world", name), MessageContainer.value("chunks", String.valueOf(started.chunks())));
            case BuildStart.Resumed resumed -> messages.messageFor(
                    resumed.chunks() == 1 ? MessageKeys.WALK_BUILD_RESUMED_ONE : MessageKeys.WALK_BUILD_RESUMED,
                    MessageContainer.value("world", name), MessageContainer.value("chunks", String.valueOf(resumed.chunks())));
            case BuildStart.AlreadyRunning __ -> messages.messageFor(MessageKeys.WALK_BUILD_RUNNING);
            case BuildStart.Loading __ -> messages.messageFor(MessageKeys.WALK_BUILD_LOADING,
                    MessageContainer.value("world", name));
            case BuildStart.Disabled __ -> messages.messageFor(MessageKeys.WALK_BUILD_DISABLED);
            case BuildStart.Stopped __ -> messages.messageFor(MessageKeys.WALK_BUILD_STOPPED);
            case BuildStart.NoChunks __ -> messages.messageFor(MessageKeys.WALK_BUILD_NO_CHUNKS,
                    MessageContainer.value("world", name));
        }), mainThread);
        return Command.SINGLE_SUCCESS;
    }

    private static @NotNull CompletableFuture<Suggestions> suggestWorlds(@NotNull SuggestionsBuilder suggestions) {
        String typed = suggestions.getRemainingLowerCase();
        for (World world : Bukkit.getWorlds()) {
            if (world.getName().toLowerCase(Locale.ROOT).startsWith(typed)) {
                suggestions.suggest(world.getName());
            }
        }
        return suggestions.buildFuture();
    }
}
