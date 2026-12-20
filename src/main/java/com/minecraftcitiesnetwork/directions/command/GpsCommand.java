package com.minecraftcitiesnetwork.directions.command;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.minecraftcitiesnetwork.directions.DirectionsPlugin;
import com.minecraftcitiesnetwork.directions.i18n.LangService;
import com.minecraftcitiesnetwork.directions.navigation.Waypoint;
import com.minecraftcitiesnetwork.directions.resolver.DestinationResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

public final class GpsCommand {
    private final DirectionsPlugin plugin;
    private final LangService lang;
    private final RegionSuggestionService suggestionService = new RegionSuggestionService();
    private final DestinationResolver destinationResolver = new DestinationResolver();

    public GpsCommand(@NotNull DirectionsPlugin plugin) {
        this.plugin = plugin;
        this.lang = plugin.lang();
    }

    public void sendUsage(@NotNull CommandSender sender) {
        lang.send(sender, "gps.usage", lang.placeholderRaw("prefix", lang.raw("prefix")));
    }

    public void sendOnlyPlayer(@NotNull CommandSender sender) {
        lang.send(sender, "command.only-player", lang.placeholderRaw("prefix", lang.raw("prefix")));
    }

    public void stop(@NotNull Player player) {
        if (plugin.navigationService().stopNavigation(player)) {
            lang.send(player, "gps.stopped", lang.placeholderRaw("prefix", lang.raw("prefix")));
        }
    }

    public void toggleAutopilot(@NotNull Player player) {
        plugin.navigationService().toggleAutopilot(player);
    }

    public void startAutopilot(@NotNull Player player) {
        plugin.navigationService().requestAutopilot(player);
    }

    public void start(@NotNull Player player, @NotNull String targetIdRaw) {
        String targetId = targetIdRaw.toLowerCase(Locale.ROOT);
        RegionManager regionManager = regionManager(player);
        if (regionManager == null) {
            return;
        }

        ProtectedRegion target = regionManager.getRegion(targetId);
        if (target == null) {
            lang.send(player, "errors.region-not-found",
                    lang.placeholderRaw("prefix", lang.raw("prefix")),
                    lang.placeholder("region", targetId));
            return;
        }

        if (regionManager.getApplicableRegions(BukkitAdapter.asBlockVector(player.getLocation()))
                .getRegions()
                .stream()
                .anyMatch(r -> r.getId().equalsIgnoreCase(targetId))) {
            lang.send(player, "errors.already-in-region",
                    lang.placeholderRaw("prefix", lang.raw("prefix")),
                    lang.stopName("region", plugin.loadedData(), targetId));
            return;
        }

        DestinationResolver.Destination destination = destinationResolver.resolve(target);
        Waypoint finalWaypoint = new Waypoint.Region(destination.requestedRegionId());
        startDirectNavigation(player, finalWaypoint);
    }

    public @NotNull RegionSuggestionService suggestions() {
        return suggestionService;
    }

    private void startDirectNavigation(@NotNull Player player, @NotNull Waypoint destination) {
        plugin.navigationService().startGpsNavigation(player, destination);
        lang.send(player, "gps.started",
                lang.placeholderRaw("prefix", lang.raw("prefix")),
                lang.waypointLabel("destination", plugin.loadedData(), destination));
    }

    private @NotNull RegionManager regionManager(@NotNull Player player) {
        RegionManager regionManager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                .get(BukkitAdapter.adapt(player.getWorld()));
        if (regionManager == null) {
            lang.send(player, "errors.region-manager-unavailable", lang.placeholderRaw("prefix", lang.raw("prefix")));
        }
        return regionManager;
    }
}