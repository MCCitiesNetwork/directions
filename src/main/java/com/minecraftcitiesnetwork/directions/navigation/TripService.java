package com.minecraftcitiesnetwork.directions.navigation;

import com.minecraftcitiesnetwork.directions.DirectionsData;
import com.minecraftcitiesnetwork.directions.graph.TransitGraph;
import com.minecraftcitiesnetwork.directions.resolver.DestinationResolver;
import com.minecraftcitiesnetwork.directions.resolver.PlayerPositionResolver;
import com.minecraftcitiesnetwork.directions.resolver.Regions;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/** Starts the trips that /directions, /gps and /compass ask for. Main thread. */
public final class TripService {
    private final AtomicReference<DirectionsData> data;
    private final NavigationService navigation;
    private final PlayerPositionResolver positions = new PlayerPositionResolver();

    public TripService(@NotNull AtomicReference<DirectionsData> data, @NotNull NavigationService navigation) {
        this.data = data;
        this.navigation = navigation;
    }

    /** Straight to a region: the arrow, a walking trail or the road. */
    public @NotNull TripResult direct(@NotNull Player player, @NotNull String region) {
        return toRegion(player, region, (regions, x, z, destination) -> direct(player, destination));
    }

    /** Straight to a place. */
    public @NotNull TripResult direct(@NotNull Player player, Waypoint.@NotNull Coordinates place) {
        return toPlace(player, place, (regions, x, z, destination) -> direct(player, destination));
    }

    /** To a region by bus and train. */
    public @NotNull TripResult byTransit(@NotNull Player player, @NotNull String region) {
        return toRegion(player, region, (regions, x, z, destination) -> byTransit(player, regions, x, z, destination));
    }

    /** To a place by bus and train. */
    public @NotNull TripResult byTransit(@NotNull Player player, Waypoint.@NotNull Coordinates place) {
        return toPlace(player, place, (regions, x, z, destination) -> byTransit(player, regions, x, z, destination));
    }

    /** Starts the trip once the destination is known to be somewhere else. */
    private interface Starter {
        @NotNull TripResult start(@NotNull RegionManager regions, double x, double z, @NotNull Waypoint destination);
    }

    private static @NotNull TripResult toRegion(@NotNull Player player, @NotNull String typed,
            @NotNull Starter starter) {
        String id = typed.toLowerCase(Locale.ROOT);
        RegionManager regions = Regions.in(player.getWorld());
        if (regions == null) {
            return new TripResult.NoRegions();
        }
        ProtectedRegion region = regions.getRegion(id);
        if (region == null) {
            return new TripResult.NoSuchRegion(id);
        }
        Waypoint destination = new Waypoint.Region(region.getId());
        if (Regions.contains(regions, id, player.getLocation())) {
            return new TripResult.AlreadyThere(destination);
        }
        DestinationResolver.Destination middle = new DestinationResolver().resolve(region);
        return starter.start(regions, middle.x(), middle.z(), destination);
    }

    private @NotNull TripResult toPlace(@NotNull Player player, Waypoint.@NotNull Coordinates place,
            @NotNull Starter starter) {
        if (!Double.isFinite(place.x()) || !Double.isFinite(place.y()) || !Double.isFinite(place.z())) {
            return new TripResult.InvalidCoordinates();
        }
        RegionManager regions = Regions.in(player.getWorld());
        if (regions == null) {
            return new TripResult.NoRegions();
        }
        if (place.isWithinRadius(player.getLocation(), data.get().settings().coordinateArrivalRadius())) {
            return new TripResult.AlreadyThere(place);
        }
        return starter.start(regions, place.x(), place.z(), place);
    }

    private @NotNull TripResult direct(@NotNull Player player, @NotNull Waypoint destination) {
        navigation.startGpsNavigation(player, destination);
        return new TripResult.Direct(destination);
    }

    private @NotNull TripResult byTransit(@NotNull Player player, @NotNull RegionManager regions, double x, double z,
            @NotNull Waypoint destination) {
        TransitGraph graph = data.get().graph();
        PlayerPositionResolver.StartResolution from = positions.resolve(player, regions, graph);
        Location at = player.getLocation();
        TripResult trip = TripPlanner.plan(graph, new TripPlanner.Start(player.getWorld().getName(), at.getX(), at.getZ(),
                from.startEdges(), from.fallbackUsed()), x, z, destination);
        switch (trip) {
            case TripResult.ByTransit found -> navigation.startNavigation(player, found.legs());
            case TripResult.OnFoot __ -> navigation.startNavigation(player, List.of(Leg.walk(destination)));
            default -> navigation.startGpsNavigation(player, destination);
        }
        return trip;
    }
}
