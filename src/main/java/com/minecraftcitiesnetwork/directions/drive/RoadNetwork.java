package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The roads of a world. Immutable, so any thread may read it. */
public final class RoadNetwork {
    private record Box(double minX, double minZ, double maxX, double maxZ) {
        static @NotNull Box of(@NotNull Line line) {
            double minX = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;
            for (Point p : line.points()) {
                minX = Math.min(minX, p.x());
                minZ = Math.min(minZ, p.z());
                maxX = Math.max(maxX, p.x());
                maxZ = Math.max(maxZ, p.z());
            }
            return new Box(minX, minZ, maxX, maxZ);
        }

        double distanceTo(double x, double z) {
            return Math.hypot(Math.max(0, Math.max(minX - x, x - maxX)), Math.max(0, Math.max(minZ - z, z - maxZ)));
        }
    }

    private final List<Road> roads;
    private final List<Box> boxes;
    private final List<DirectedRoad> directed;
    private final List<List<DirectedRoad>> directions;
    private final Map<Integer, List<DirectedRoad>> directionsById = new HashMap<>();
    private final DirectedRoad[] reverse;
    private final Map<Integer, List<DirectedRoad>> leaving = new HashMap<>();

    /** @param roads each with its own id */
    public RoadNetwork(@NotNull Collection<Road> roads) {
        this.roads = List.copyOf(roads);
        this.boxes = this.roads.stream().map(road -> Box.of(road.line())).toList();
        List<DirectedRoad> all = new ArrayList<>();
        List<List<DirectedRoad>> byRoad = new ArrayList<>();
        for (Road road : this.roads) {
            DirectedRoad forward = new DirectedRoad(all.size(), road, true, road.from(), road.to(), road.line());
            all.add(forward);
            if (road.oneway()) {
                byRoad.add(List.of(forward));
            } else {
                DirectedRoad back = new DirectedRoad(all.size(), road, false, road.to(), road.from(), road.line().reversed());
                all.add(back);
                byRoad.add(List.of(forward, back));
            }
        }
        this.directed = List.copyOf(all);
        this.directions = List.copyOf(byRoad);
        this.reverse = new DirectedRoad[all.size()];
        for (List<DirectedRoad> pair : directions) {
            directionsById.put(pair.getFirst().road().id(), pair);
            if (pair.size() == 2) {
                reverse[pair.get(0).index()] = pair.get(1);
                reverse[pair.get(1).index()] = pair.get(0);
            }
        }
        for (DirectedRoad road : directed) {
            leaving.computeIfAbsent(road.start(), node -> new ArrayList<>()).add(road);
        }
        leaving.replaceAll((node, ways) -> List.copyOf(ways));
    }

    public @NotNull List<Road> roads() {
        return roads;
    }

    public @NotNull List<DirectedRoad> directed() {
        return directed;
    }

    /** The roads that can be driven away from a junction. */
    public @NotNull List<DirectedRoad> leaving(int node) {
        return leaving.getOrDefault(node, List.of());
    }

    /** The same road the other way, or null when it is one-way. */
    public @Nullable DirectedRoad reverse(@NotNull DirectedRoad road) {
        return reverse[road.index()];
    }

    /** The directions a road can be driven in, forward first. */
    public @NotNull List<DirectedRoad> directions(@NotNull Road road) {
        return directionsById.get(road.id());
    }

    /** The nearest point of each road within a distance, for each direction it can be driven; nearest first. */
    public @NotNull List<RoadPosition> near(double x, double z, double radius) {
        List<RoadPosition> found = new ArrayList<>();
        for (int i = 0; i < roads.size(); i++) {
            if (boxes.get(i).distanceTo(x, z) > radius) {
                continue;
            }
            Line line = roads.get(i).line();
            Line.Near near = line.nearest(x, z, 0, line.length());
            if (near.distance() <= radius) {
                for (DirectedRoad road : directions.get(i)) {
                    found.add(new RoadPosition(road, road.along(near.along()), near.distance(), near.point()));
                }
            }
        }
        found.sort(Comparator.comparingDouble(RoadPosition::offset));
        return found;
    }

    /** The nearest point of any road, or null when there are no roads. */
    public @Nullable RoadPosition nearest(double x, double z) {
        RoadPosition best = null;
        for (int i = 0; i < roads.size(); i++) {
            if (best != null && boxes.get(i).distanceTo(x, z) >= best.offset()) {
                continue;
            }
            Line line = roads.get(i).line();
            Line.Near near = line.nearest(x, z, 0, line.length());
            if (best == null || near.distance() < best.offset()) {
                best = new RoadPosition(directions.get(i).getFirst(), near.along(), near.distance(), near.point());
            }
        }
        return best;
    }
}
