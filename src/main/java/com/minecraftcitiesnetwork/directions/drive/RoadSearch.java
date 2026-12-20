package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.stream.Collectors;

/**
 * Finds the way by road. It searches over roads in the direction driven, not over junctions, because what a
 * turn costs depends on the road it is made from.
 */
public final class RoadSearch {
    /** A route and its cost, in blocks of driving. */
    public record Found(@NotNull RoadRoute route, double cost) {
    }

    private record Entry(double cost, int road) {
    }

    /** The end of a route: its last road, and the road before that (-1 when the route starts on the last road). */
    private record Best(double cost, @NotNull DirectedRoad last, int before, @Nullable RoadPosition start,
            @NotNull RoadEnd end) {
    }

    private static final double START_RADIUS = 24;
    private static final double START_HEIGHT = 5;
    private static final double ON_MARGIN = 8;
    private static final double WALK_COST = 2;
    private static final double TURN_COST = 15;
    private static final double BACK_COST = 60;
    private static final double GUESSED_RATE = 1.5;
    private static final double CLOSED_RATE = 20;
    private static final double SHARP = 60;
    private static final double MEASURE = 12;

    private RoadSearch() {
    }

    /**
     * Where a player can join the roads.
     *
     * @param heading which way they are moving, or null when they are not; kept to when any road allows it
     */
    public static @NotNull List<RoadPosition> starts(@NotNull RoadNetwork network, @NotNull Point player,
            @Nullable Point heading) {
        List<RoadPosition> near = network.near(player.x(), player.z(), START_RADIUS).stream()
                .filter(p -> isLevel(p.point(), player)).toList();
        // On a road, the others nearby are not a way to start: the player would have to leave it to reach them.
        List<RoadPosition> on = near.stream().filter(p -> isOn(p.road().road().width(), p.offset())).toList();
        if (!on.isEmpty()) {
            near = on;
        }
        if (heading == null) {
            return near;
        }
        List<RoadPosition> facing = near.stream().filter(p -> {
            Point road = p.road().line().heading(p.along() - 1, p.along() + 1);
            return road.x() * heading.x() + road.z() * heading.z() >= 0;
        }).toList();
        return facing.isEmpty() ? near : facing;
    }

    /** Whether a player that far from the middle of a road is still on it, or beside it. */
    static boolean isOn(double width, double offset) {
        return offset <= width / 2 + ON_MARGIN;
    }

    /** Whether a player at that height can be on the road there, and not on one above or below it. */
    static boolean isLevel(@NotNull Point road, @NotNull Point player) {
        return Math.abs(road.y() - player.y()) <= START_HEIGHT;
    }

    /** The cheapest route from any start to any end, or null when there is none. */
    public static @Nullable Found find(@NotNull RoadNetwork network, @NotNull List<RoadPosition> starts,
            @NotNull List<RoadEnd> ends) {
        int n = network.directed().size();
        double[] cost = new double[n];
        Arrays.fill(cost, Double.POSITIVE_INFINITY);
        int[] parent = new int[n];
        RoadPosition[] startOf = new RoadPosition[n];
        Map<Integer, List<RoadEnd>> endsByRoad = ends.stream().collect(Collectors.groupingBy(e -> e.road().id()));
        PriorityQueue<Entry> open = new PriorityQueue<>(
                Comparator.comparingDouble(Entry::cost).thenComparingInt(Entry::road));
        Best best = null;

        for (RoadPosition start : starts) {
            DirectedRoad road = start.road();
            for (RoadEnd end : endsByRoad.getOrDefault(road.road().id(), List.of())) {
                double driven = road.along(end.along()) - start.along();
                if (driven >= 0) {
                    best = better(best, new Best(start.offset() + driven * rate(road) + WALK_COST * end.walk(),
                            road, -1, start, end));
                }
            }
            double g = start.offset() + (road.length() - start.along()) * rate(road);
            if (g < cost[road.index()]) {
                cost[road.index()] = g;
                parent[road.index()] = -1;
                startOf[road.index()] = start;
                open.add(new Entry(g, road.index()));
            }
        }
        while (!open.isEmpty()) {
            Entry entry = open.poll();
            if (entry.cost() > cost[entry.road()]) {
                continue;
            }
            if (best != null && entry.cost() >= best.cost()) {
                break;
            }
            DirectedRoad at = network.directed().get(entry.road());
            List<DirectedRoad> ways = network.leaving(at.end());
            for (DirectedRoad next : ways) {
                boolean back = next == network.reverse(at);
                if (back && otherOpen(ways, next)) {
                    continue;
                }
                double c = entry.cost() + (back ? BACK_COST : sharp(at, next) ? TURN_COST : 0);
                for (RoadEnd end : endsByRoad.getOrDefault(next.road().id(), List.of())) {
                    best = better(best, new Best(c + next.along(end.along()) * rate(next) + WALK_COST * end.walk(),
                            next, at.index(), null, end));
                }
                double g = c + next.length() * rate(next);
                if (g < cost[next.index()]) {
                    cost[next.index()] = g;
                    parent[next.index()] = at.index();
                    startOf[next.index()] = null;
                    open.add(new Entry(g, next.index()));
                }
            }
        }
        return best == null ? null : found(network, best, parent, startOf);
    }

    /** Whether there is any way on but turning back or driving into what closes a road. */
    private static boolean otherOpen(@NotNull List<DirectedRoad> ways, @NotNull DirectedRoad back) {
        for (DirectedRoad way : ways) {
            if (way != back && !way.road().closed()) {
                return true;
            }
        }
        return false;
    }

    private static @NotNull Best better(@Nullable Best best, @NotNull Best other) {
        return best == null || other.cost() < best.cost() ? other : best;
    }

    private static double rate(@NotNull DirectedRoad road) {
        if (road.road().closed()) {
            return CLOSED_RATE;
        }
        return road.road().guessed() ? GUESSED_RATE : 1;
    }

    private static boolean sharp(@NotNull DirectedRoad from, @NotNull DirectedRoad to) {
        return Math.abs(Angles.between(from.line().heading(from.length() - MEASURE, from.length()),
                to.line().heading(0, MEASURE))) >= SHARP;
    }

    private static @NotNull Found found(@NotNull RoadNetwork network, @NotNull Best best, int @NotNull [] parent,
            RoadPosition @NotNull [] startOf) {
        List<DirectedRoad> roads = new ArrayList<>(List.of(best.last()));
        RoadPosition start = best.start();
        for (int at = best.before(); at >= 0; at = parent[at]) {
            roads.add(network.directed().get(at));
            start = startOf[at];
        }
        double end = best.last().along(best.end().along());
        return new Found(new RoadRoute(network, roads.reversed(), start.along(), end, best.end().walk()), best.cost());
    }
}
