package com.minecraftcitiesnetwork.directions.navigation;

import com.minecraftcitiesnetwork.directions.graph.TransitGraph;
import com.minecraftcitiesnetwork.directions.model.Stop;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Finds the way by bus and train. */
public final class TripPlanner {
    private static final String START_NODE = "__start__";
    private static final String DEST_NODE = "__dest__";

    /**
     * Where a trip starts.
     *
     * @param stops how far it is to walk to each stop it may start from
     * @param far   whether none is within walking distance, so that {@code stops} is the nearest
     */
    public record Start(@NotNull String world, double x, double z, @NotNull Map<String, Double> stops, boolean far) {
    }

    private TripPlanner() {
    }

    /** @return NoTransit, OnFoot or ByTransit */
    public static @NotNull TripResult plan(@NotNull TransitGraph graph, @NotNull Start start, double destX, double destZ,
            @NotNull Waypoint destination) {
        List<TransitGraph.StopDistance> near = graph.stopsWithinDistance(destX, destZ, start.world());
        boolean farDestination = near.isEmpty();
        if (farDestination) {
            near = graph.nearestStops(destX, destZ, start.world(), 1);
        }
        if (start.stops().isEmpty() || near.isEmpty()) {
            return new TripResult.NoTransit(destination);
        }
        Map<String, Double> ends = new HashMap<>();
        for (TransitGraph.StopDistance stop : near) {
            ends.put(stop.stopId(), stop.distance());
        }
        List<String> nodes = (graph.hasFixedCostLines()
                ? graph.route(START_NODE, DEST_NODE, start.stops(), ends)
                : graph.routeAStar(START_NODE, start.x(), start.z(), DEST_NODE, destX, destZ, start.stops(), ends)).pathNodes();
        if (nodes.isEmpty()) {
            return new TripResult.NoTransit(destination);
        }
        List<TripResult.Step> steps = steps(graph, start, nodes);
        if (steps.stream().noneMatch(step -> step instanceof TripResult.Step.Ride)) {
            return new TripResult.OnFoot(destination, destX - start.x(), destZ - start.z());
        }
        return new TripResult.ByTransit(destination,
                LegPlanner.plan(nodes, START_NODE, DEST_NODE, destination, graph::isTransitHop),
                steps, start.far(), farDestination);
    }

    private static @NotNull List<TripResult.Step> steps(@NotNull TransitGraph graph, @NotNull Start start,
            @NotNull List<String> nodes) {
        List<TripResult.Step> steps = new ArrayList<>();
        for (int i = 0; i + 1 < nodes.size(); i++) {
            String from = nodes.get(i);
            String to = nodes.get(i + 1);
            if (from.equals(START_NODE)) {
                Stop stop = graph.stopsById().get(to);
                steps.add(new TripResult.Step.WalkToStop(to, stop.x() - start.x(), stop.z() - start.z()));
            } else if (to.equals(DEST_NODE)) {
                steps.add(new TripResult.Step.WalkToDestination(from));
            } else if (graph.isTransitHop(from, to)) {
                steps.add(new TripResult.Step.Ride(graph.transitLineNames(from, to), from, to));
            } else {
                steps.add(new TripResult.Step.WalkBetween(from, to));
            }
        }
        return steps;
    }
}
