package com.minecraftcitiesnetwork.directions.command;

import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.navigation.NavigationService;
import com.minecraftcitiesnetwork.directions.resolver.Regions;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** What the three commands have in common. */
@SuppressWarnings("UnstableApiUsage")
final class CommandSupport {
    private CommandSupport() {
    }

    static @NotNull Predicate<CommandSourceStack> permitted(@NotNull String permission) {
        return source -> source.getSender().hasPermission(permission);
    }

    /** Runs this for a player. Tells anyone else that only players can. */
    static int asPlayer(@NotNull CommandContext<CommandSourceStack> context, @NotNull MessageContainer messages,
            @NotNull Consumer<Player> run) {
        if (context.getSource().getSender() instanceof Player player) {
            run.accept(player);
            return Command.SINGLE_SUCCESS;
        }
        return reply(context, messages, MessageKeys.COMMAND_ONLY_PLAYER);
    }

    static int reply(@NotNull CommandContext<CommandSourceStack> context, @NotNull MessageContainer messages,
            @NotNull String key) {
        context.getSource().getSender().sendMessage(messages.messageFor(key));
        return Command.SINGLE_SUCCESS;
    }

    /** Ends the player's trip. Says nothing when they have none. */
    static int stop(@NotNull CommandContext<CommandSourceStack> context, @NotNull NavigationService navigation,
            @NotNull MessageContainer messages, @NotNull String stopped) {
        return asPlayer(context, messages, player -> {
            if (navigation.stopNavigation(player)) {
                player.sendMessage(messages.messageFor(stopped));
            }
        });
    }

    static @NotNull CompletableFuture<Suggestions> suggestRegions(@NotNull CommandContext<CommandSourceStack> context,
            @NotNull SuggestionsBuilder suggestions) {
        if (context.getSource().getSender() instanceof Player player) {
            Regions.startingWith(player.getWorld(), suggestions.getRemainingLowerCase()).forEach(suggestions::suggest);
        }
        return suggestions.buildFuture();
    }
}
