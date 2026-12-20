package com.minecraftcitiesnetwork.directions.command;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.minecraftcitiesnetwork.directions.DirectionsPlugin;
import com.minecraftcitiesnetwork.directions.config.ConfigLoader;
import com.minecraftcitiesnetwork.directions.graph.TransitGraph;
import com.minecraftcitiesnetwork.directions.i18n.LangService;
import com.minecraftcitiesnetwork.directions.model.RouteResult;
import com.minecraftcitiesnetwork.directions.model.Stop;
import com.minecraftcitiesnetwork.directions.navigation.Leg;
import com.minecraftcitiesnetwork.directions.navigation.LegPlanner;
import com.minecraftcitiesnetwork.directions.navigation.Waypoint;
import com.minecraftcitiesnetwork.directions.resolver.DestinationResolver;
import com.minecraftcitiesnetwork.directions.resolver.PlayerPositionResolver;
import com.minecraftcitiesnetwork.directions.walk.bukkit.CoarseBuilder;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkSearchService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class DirectionsCommand {
    private static final String START_NODE = "__start__";
    private static final String DEST_NODE = "__dest__";

    private final DirectionsPlugin plugin;
    private final LangService lang;
    private final RegionSuggestionService suggestionService = new RegionSuggestionService();
    private final DestinationResolver destinationResolver = new DestinationResolver();
    private final PlayerPositionResolver playerPositionResolver = new PlayerPositionResolver();

    public DirectionsCommand(@NotNull DirectionsPlugin plugin) {
        this.plugin = plugin;
        this.lang = plugin.lang();
    }

    public void sendUsage(@NotNull CommandSender sender) {
        lang.send(sender, "command.usage", lang.placeholderRaw("prefix", lang.raw("prefix")));
    }

    public void sendOnlyPlayer(@NotNull CommandSender sender) {
        lang.send(sender, "command.only-player", lang.placeholderRaw("prefix", lang.raw("prefix")));
    }

    public void reload(@NotNull CommandSender sender) {
        plugin.reloadDirectionsData();
        lang.send(sender, "command.reloaded", lang.placeholderRaw("prefix", lang.raw("prefix")));
    }

    public void debugWalk(@NotNull CommandSender sender) {
        WalkSearchService service = plugin.walkService();
        if (service == null) {
            lang.send(sender, "walk.debug-disabled", lang.placeholderRaw("prefix", lang.raw("prefix")));
        } else {
            for (String line : service.stats().describe(service.cachedChunks())) {
                sender.sendMessage(Component.text(line));
            }
        }
        List<String> lines = new ArrayList<>(plugin.coarseGraphs().describe());
        lines.addAll(plugin.coarseBuilder().describe());
        if (sender instanceof Player player) {
            lines.add(plugin.roadNetworks().describe(player.getWorld().getName()));
        }
        lines.addAll(plugin.navigationService().describe());
        Runtime runtime = Runtime.getRuntime();
        long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        lines.add("Heap: used " + usedMb + " MB of " + runtime.maxMemory() / (1024 * 1024) + " MB");
        for (String line : lines) {
            sender.sendMessage(Component.text(line));
        }
    }

    public void walkBuild(@NotNull CommandSender sender, @NotNull String worldName) {
        TagResolver prefix = lang.placeholderRaw("prefix", lang.raw("prefix"));
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            lang.send(sender, "walk.build-no-world", prefix, lang.placeholder("world", worldName));
            return;
        }
        CoarseBuilder builder = plugin.coarseBuilder();
        switch (builder.start(world, sender)) {
            case STARTED -> lang.send(sender, "walk.build-started", prefix,
                    lang.placeholder("world", world.getName()),
                    lang.placeholder("chunks", String.valueOf(builder.total())));
            case RESUMED -> lang.send(sender, "walk.build-resumed", prefix,
                    lang.placeholder("world", world.getName()),
                    lang.placeholder("chunks", String.valueOf(builder.total())));
            case ALREADY_RUNNING -> lang.send(sender, "walk.build-running", prefix);
            case LOADING -> lang.send(sender, "walk.build-loading", prefix, lang.placeholder("world", world.getName()));
            case DISABLED -> lang.send(sender, "walk.build-disabled", prefix);
            case NO_CHUNKS -> lang.send(sender, "walk.build-no-chunks", prefix, lang.placeholder("world", world.getName()));
        }
    }

    public void walkBuildStop(@NotNull CommandSender sender) {
        TagResolver prefix = lang.placeholderRaw("prefix", lang.raw("prefix"));
        if (plugin.coarseBuilder().stop()) {
            lang.send(sender, "walk.build-stopped", prefix);
        } else {
            lang.send(sender, "walk.build-none", prefix);
        }
    }

    public void stop(@NotNull Player player) {
        if (plugin.navigationService().stopNavigation(player)) {
            lang.send(player, "command.stopped", lang.placeholderRaw("prefix", lang.raw("prefix")));
        }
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

        lang.send(player, "command.started-header",
                lang.placeholderRaw("prefix", lang.raw("prefix")),
                lang.regionDestination("destination", plugin.loadedData(), targetId));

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
        double destX = destination.x();
        double destZ = destination.z();
        Waypoint finalWaypoint = new Waypoint.Region(destination.requestedRegionId());
        routeAndNavigate(player, regionManager, destX, destZ, finalWaypoint);
    }

    public void startAt(@NotNull Player player, double x, double z) {
        startAt(player, x, player.getLocation().getY(), z, false);
    }

    public void startAt(@NotNull Player player, double x, double y, double z) {
        startAt(player, x, y, z, true);
    }

    private void startAt(@NotNull Player player, double x, double y, double z, boolean includeY) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            lang.send(player, "errors.invalid-coordinates", lang.placeholderRaw("prefix", lang.raw("prefix")));
            return;
        }

        RegionManager regionManager = regionManager(player);
        if (regionManager == null) {
            return;
        }

        Waypoint.Coordinates destination = new Waypoint.Coordinates(x, y, z, includeY);
        lang.send(player, "command.started-header",
                lang.placeholderRaw("prefix", lang.raw("prefix")),
                lang.waypointLabel("destination", plugin.loadedData(), destination));

        double arrivalRadius = plugin.loadedData().coordinateArrivalRadius();
        if (destination.isWithinRadius(player.getLocation(), arrivalRadius)) {
            lang.send(player, "errors.already-at-coordinates",
                    lang.placeholderRaw("prefix", lang.raw("prefix")),
                    lang.waypointLabel("destination", plugin.loadedData(), destination));
            return;
        }

        routeAndNavigate(player, regionManager, x, z, destination);
    }

    private void routeAndNavigate(
            @NotNull Player player,
            @NotNull RegionManager regionManager,
            double destX,
            double destZ,
            @NotNull Waypoint finalWaypoint
    ) {
        TransitGraph graph = plugin.transitGraph();

        PlayerPositionResolver.StartResolution startResolution =
                playerPositionResolver.resolve(player, regionManager, graph);
        if (startResolution.startEdges().isEmpty()) {
            startGpsFallback(player, finalWaypoint);
            return;
        }

        List<TransitGraph.StopDistance> nearDestination = graph.stopsWithinDistance(destX, destZ, player.getWorld().getName());
        boolean destinationFallback = nearDestination.isEmpty();
        if (destinationFallback) {
            nearDestination = graph.nearestStops(destX, destZ, player.getWorld().getName(), 1);
        }
        if (nearDestination.isEmpty()) {
            startGpsFallback(player, finalWaypoint);
            return;
        }

        Map<String, Double> destinationEdges = new HashMap<>();
        for (TransitGraph.StopDistance sd : nearDestination) {
            destinationEdges.put(sd.stopId(), sd.distance());
        }

        Location playerLoc = player.getLocation();
        RouteResult route = graph.hasFixedCostLines()
                ? graph.route(START_NODE, DEST_NODE, startResolution.startEdges(), destinationEdges)
                : graph.routeAStar(START_NODE, playerLoc.getX(), playerLoc.getZ(), DEST_NODE, destX, destZ, startResolution.startEdges(), destinationEdges);
        if (route.pathNodes().isEmpty()) {
            startGpsFallback(player, finalWaypoint);
            return;
        }

        List<Leg> legs = LegPlanner.plan(route.pathNodes(), START_NODE, DEST_NODE, finalWaypoint, graph::isTransitHop);

        if (!hasTransitHop(route.pathNodes(), graph)) {
            sendDirectWalk(player, playerLoc, destX, destZ, finalWaypoint);
            plugin.navigationService().startNavigation(player, List.of(Leg.walk(finalWaypoint)));
            sendStartedNavigation(player, finalWaypoint);
            return;
        }

        plugin.navigationService().startNavigation(player, legs);
        sendStartedNavigation(player, finalWaypoint);
        sendRoute(player, route.pathNodes(), graph, startResolution.fallbackUsed(), destinationFallback, finalWaypoint);
        sendSwitchToDirectHint(player, finalWaypoint);
    }

    private @NotNull RegionManager regionManager(@NotNull Player player) {
        RegionManager regionManager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                .get(BukkitAdapter.adapt(player.getWorld()));
        if (regionManager == null) {
            lang.send(player, "errors.region-manager-unavailable", lang.placeholderRaw("prefix", lang.raw("prefix")));
        }
        return regionManager;
    }

    private void sendRoute(@NotNull Player player,
                           @NotNull List<String> nodes,
                           @NotNull TransitGraph graph,
                           boolean startFallback,
                           boolean destinationFallback,
                           @NotNull Waypoint finalWaypoint) {
        ConfigLoader.LoadedData loadedData = plugin.loadedData();
        List<Step> steps = new ArrayList<>();

        for (int i = 0; i + 1 < nodes.size(); i++) {
            String from = nodes.get(i);
            String to = nodes.get(i + 1);

            if (from.equals(START_NODE)) {
                steps.add(new Step("directions.walk-to-stop",
                        lang.stopName("to", loadedData, to),
                        lang.placeholder("hint", directionHint(player.getLocation(), graph.stopsById().get(to)))));
                continue;
            }
            if (to.equals(DEST_NODE)) {
                Stop stop = graph.stopsById().get(from);
                if (stop != null) {
                    steps.add(new Step("directions.walk-to-destination",
                            lang.stopName("from", loadedData, stop.regionId()),
                            lang.waypointLabel("destination", loadedData, finalWaypoint)));
                }
                continue;
            }

            if (graph.isTransitHop(from, to)) {
                Set<String> lines = graph.transitLineNames(from, to);
                String lineText = lines.isEmpty()
                        ? "transit"
                        : lines.stream()
                        .map(loadedData::displayLine)
                        .sorted()
                        .collect(Collectors.joining(", "));
                steps.add(new Step("directions.take-line",
                        lang.lineNames("line", lineText),
                        lang.stopName("from", loadedData, from),
                        lang.stopName("to", loadedData, to)));
            } else {
                steps.add(new Step("directions.walk-between-stops",
                        lang.stopName("from", loadedData, from),
                        lang.stopName("to", loadedData, to)));
            }
        }

        int n = 1;
        for (Step step : steps) {
            TagResolver[] withStep = prepend(step.placeholders(), lang.placeholder("step", String.valueOf(n)));
            lang.send(player, step.key(), withStep);
            n++;
        }

        if (startFallback) {
            lang.send(player, "directions.warn-start-fallback");
        }
        if (destinationFallback) {
            lang.send(player, "directions.warn-destination-fallback");
        }
    }

    private void sendSwitchToDirectHint(@NotNull Player player, @NotNull Waypoint destination) {
        String command = directNavigationCommand(destination);
        lang.send(player, "directions.switch-to-direct",
                lang.placeholderRaw("command", command));
    }

    private static @NotNull String directNavigationCommand(@NotNull Waypoint destination) {
        return switch (destination) {
            case Waypoint.Region region -> "/gps " + region.id();
            case Waypoint.Coordinates coords -> {
                if (coords.includeY()) {
                    yield "/compass " + formatCoord(coords.x()) + " " + formatCoord(coords.y()) + " " + formatCoord(coords.z());
                }
                yield "/compass " + formatCoord(coords.x()) + " " + formatCoord(coords.z());
            }
        };
    }

    private static @NotNull String formatCoord(double value) {
        if (Math.rint(value) == value) {
            return String.valueOf((long) value);
        }
        return String.format("%.1f", value);
    }

    private static @NotNull String directionHint(@NotNull Location from, @Nullable Stop to) {
        if (to == null) {
            return "?";
        }
        double dx = to.x() - from.getX();
        double dz = to.z() - from.getZ();
        double blocks = Math.sqrt(dx * dx + dz * dz);
        return Math.round(blocks) + " blocks " + cardinalFromDelta(dx, dz);
    }

    private static @NotNull String cardinalFromDelta(double dx, double dz) {
        double angle = Math.toDegrees(Math.atan2(dx, -dz));
        if (angle < 0) {
            angle += 360;
        }
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int idx = (int) Math.round(angle / 45.0) % 8;
        return dirs[idx];
    }

    private static boolean hasTransitHop(@NotNull List<String> nodes, @NotNull TransitGraph graph) {
        for (int i = 0; i + 1 < nodes.size(); i++) {
            if (graph.isTransitHop(nodes.get(i), nodes.get(i + 1))) {
                return true;
            }
        }
        return false;
    }

    private void sendDirectWalk(@NotNull Player player, @NotNull Location from, double toX, double toZ,
            @NotNull Waypoint finalWaypoint) {
        double dx = toX - from.getX();
        double dz = toZ - from.getZ();
        double blocks = Math.sqrt(dx * dx + dz * dz);
        lang.send(player, "directions.direct-walk",
                lang.placeholder("step", "1"),
                lang.waypointLabel("destination", plugin.loadedData(), finalWaypoint),
                lang.placeholder("distance", String.valueOf(Math.round(blocks))),
                lang.placeholder("direction", cardinalFromDelta(dx, dz)));
    }

    private void sendStartedNavigation(@NotNull Player player, @NotNull Waypoint destination) {
        lang.send(player, "command.started-navigation",
                lang.placeholderRaw("prefix", lang.raw("prefix")),
                lang.waypointLabel("destination", plugin.loadedData(), destination));
    }

    private void startGpsFallback(@NotNull Player player, @NotNull Waypoint finalWaypoint) {
        plugin.navigationService().startGpsNavigation(player, finalWaypoint);
        lang.send(player, "directions.gps-fallback",
                lang.placeholderRaw("prefix", lang.raw("prefix")),
                lang.waypointLabel("destination", plugin.loadedData(), finalWaypoint));
    }

    private static TagResolver @NotNull [] prepend(TagResolver @NotNull [] rest, @NotNull TagResolver first) {
        TagResolver[] out = new TagResolver[rest.length + 1];
        out[0] = first;
        System.arraycopy(rest, 0, out, 1, rest.length);
        return out;
    }

    private record Step(@NotNull String key, @NotNull TagResolver... placeholders) {
    }

    public @NotNull RegionSuggestionService suggestions() {
        return suggestionService;
    }

}
