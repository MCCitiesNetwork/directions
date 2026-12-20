package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.Bounds;
import com.minecraftcitiesnetwork.directions.walk.Goal;
import com.minecraftcitiesnetwork.directions.walk.coarse.ChunkKeys;
import com.minecraftcitiesnetwork.directions.walk.coarse.CoarseGraph;
import com.minecraftcitiesnetwork.directions.walk.coarse.CoarseNode;
import com.minecraftcitiesnetwork.directions.walk.coarse.CoarsePlanner;
import com.minecraftcitiesnetwork.directions.walk.coarse.CoarseSearch;
import com.minecraftcitiesnetwork.directions.walk.coarse.ComponentId;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Finds where to leave the road for a destination: the roads that are the shortest walk from it, so that a
 * building is reached by the street its entrance opens on to. Any thread.
 */
public final class RoadEnds {
    /** A block of a road. */
    private record Sample(double along, @NotNull Point at) {
    }

    /** Where a road passes through one chunk. A road that comes back to a chunk has another step there. */
    private record Step(@NotNull Track track, int number, int chunkX, int chunkZ, @NotNull List<Sample> samples) {
        /** Whether a player standing on the road here could be on the node. */
        boolean mayBe(@NotNull CoarseNode node) {
            return samples.stream().anyMatch(s -> s.at().y() + 1 >= node.minY() - 1 && s.at().y() + 1 <= node.maxY() + 1);
        }

        @NotNull Sample closest(@NotNull ToDoubleFunction<Point> distance) {
            return samples.stream().min(Comparator.comparingDouble(s -> distance.applyAsDouble(s.at()))).orElseThrow();
        }
    }

    private record Track(@NotNull Road road, @NotNull List<Step> steps) {
    }

    private record Entry(double cost, @NotNull CoarseNode node, @Nullable ComponentId from, double fromCost) {
    }

    private static final double MAX_WALK = 400;
    /** Roads this much further than the closest still count, so the right side of a street can win. */
    private static final double WITHIN = 12;
    private static final int MAX_ENDS = 8;
    private static final double CHUNK_DIAGONAL = 23;
    /** A room can look like the road beside it for a chunk or two, but not for this many. */
    private static final int SURE_STEPS = 3;
    private static final int CLOCK_CHECK_MASK = 255;

    private final List<Track> tracks = new ArrayList<>();
    private final Map<Long, List<Step>> byChunk = new HashMap<>();

    public RoadEnds(@NotNull RoadNetwork network) {
        for (Road road : network.roads()) {
            Track track = new Track(road, new ArrayList<>());
            for (int i = 0; i <= Math.ceil(road.line().length()); i++) {
                double along = Math.min(i, road.line().length());
                Point at = road.line().at(along);
                int chunkX = (int) Math.floor(at.x()) >> 4;
                int chunkZ = (int) Math.floor(at.z()) >> 4;
                Step step = track.steps().isEmpty() ? null : track.steps().getLast();
                if (step == null || step.chunkX() != chunkX || step.chunkZ() != chunkZ) {
                    step = new Step(track, track.steps().size(), chunkX, chunkZ, new ArrayList<>());
                    track.steps().add(step);
                    byChunk.computeIfAbsent(ChunkKeys.key(chunkX, chunkZ), key -> new ArrayList<>()).add(step);
                }
                step.samples().add(new Sample(along, at));
            }
            tracks.add(track);
        }
    }

    /**
     * The roads that are the shortest walk from a destination, best first. Without a graph, or when no road
     * can be walked to, the nearest roads on the map.
     */
    public @NotNull List<RoadEnd> find(@Nullable CoarseGraph graph, @NotNull Goal goal, int maxExpansions,
            long deadlineNanos) {
        List<RoadEnd> ends = graph == null ? List.of()
                : choose(walk(graph, goal, maxExpansions, deadlineNanos));
        return ends.isEmpty() ? nearest(goal.bounds()) : ends;
    }

    /** The roads nearest to a destination on the map, best first. */
    public @NotNull List<RoadEnd> nearest(@NotNull Bounds destination) {
        List<RoadEnd> ends = new ArrayList<>();
        for (Track track : tracks) {
            RoadEnd best = null;
            for (Step step : track.steps()) {
                Sample sample = step.closest(p -> distance(destination, p));
                double distance = distance(destination, sample.at());
                if (best == null || distance < best.walk()) {
                    best = new RoadEnd(track.road(), sample.along(), distance);
                }
            }
            ends.add(best);
        }
        return choose(ends);
    }

    /** Horizontal distance from a place to the nearest edge of a box of cells. */
    static double distance(@NotNull Bounds box, @NotNull Point p) {
        return Math.hypot(Math.max(0, Math.max(box.minX() - p.x(), p.x() - box.maxX() - 1)),
                Math.max(0, Math.max(box.minZ() - p.z(), p.z() - box.maxZ() - 1)));
    }

    /** Walks outward from the destination until it has met the closest roads. */
    private @NotNull Collection<RoadEnd> walk(@NotNull CoarseGraph graph, @NotNull Goal goal, int maxExpansions,
            long deadlineNanos) {
        Map<Integer, RoadEnd> ends = new HashMap<>();
        Map<Integer, List<Set<ComponentId>>> grounds = new HashMap<>();
        Map<ComponentId, Double> best = new HashMap<>();
        PriorityQueue<Entry> open = new PriorityQueue<>(Comparator.comparingDouble(Entry::cost));
        for (ComponentId id : CoarsePlanner.goalNodes(graph, goal)) {
            CoarseNode node = graph.node(id);
            if (node != null) {
                best.put(id, 0.0);
                open.add(new Entry(0, node, null, 0));
            }
        }
        double limit = MAX_WALK;
        Set<ComponentId> settled = new HashSet<>();
        while (!open.isEmpty()) {
            Entry entry = open.poll();
            if (entry.cost() > limit || settled.size() >= maxExpansions) {
                break;
            }
            ComponentId id = entry.node().id();
            if (!settled.add(id)) {
                continue;
            }
            if ((settled.size() & CLOCK_CHECK_MASK) == 0 && System.nanoTime() > deadlineNanos) {
                break;
            }
            for (Step step : byChunk.getOrDefault(ChunkKeys.key(id.chunkX(), id.chunkZ()), List.of())) {
                Road road = step.track().road();
                if (!grounds.computeIfAbsent(road.id(), key -> ground(step.track(), graph)).get(step.number()).contains(id)) {
                    continue;
                }
                RoadEnd end = reached(step, entry, goal);
                ends.merge(road.id(), end, (a, b) -> b.walk() < a.walk() ? b : a);
                if (!road.highway() && !road.closed()) {
                    limit = Math.min(limit, end.walk() + WITHIN + CHUNK_DIAGONAL);
                }
            }
            for (ComponentId next : entry.node().edges()) {
                CoarseNode node = graph.node(next);
                double cost = entry.cost() + CoarseSearch.distance(id, next);
                if (node != null && cost < best.getOrDefault(next, Double.POSITIVE_INFINITY)) {
                    best.put(next, cost);
                    open.add(new Entry(cost, node, id, entry.cost()));
                }
            }
        }
        return ends.values();
    }

    /** The end for a road met at a step, measured from where the walk came into its chunk. */
    private static @NotNull RoadEnd reached(@NotNull Step step, @NotNull Entry entry, @NotNull Goal goal) {
        ComponentId from = entry.from();
        ToDoubleFunction<Point> walk = from == null
                ? p -> goal.estimate((int) Math.floor(p.x()), (int) Math.floor(p.y()) + 1, (int) Math.floor(p.z()))
                : p -> Math.hypot(p.distanceTo(from.x(), from.z()), p.y() + 1 - from.y());
        Sample sample = step.closest(walk);
        return new RoadEnd(step.track().road(), sample.along(), entry.fromCost() + walk.applyAsDouble(sample.at()));
    }

    /**
     * For each step of a road, the nodes that are the road's own ground. Several nodes of a chunk can be at
     * the road's height; the road is the one that carries on from chunk to chunk along it.
     */
    private static @NotNull List<Set<ComponentId>> ground(@NotNull Track track, @NotNull CoarseGraph graph) {
        List<List<CoarseNode>> candidates = new ArrayList<>();
        for (Step step : track.steps()) {
            candidates.add(graph.nodesOf(step.chunkX(), step.chunkZ()).stream().filter(step::mayBe).toList());
        }
        List<int[]> before = runs(candidates);
        List<int[]> after = runs(candidates.reversed()).reversed();
        List<Set<ComponentId>> ground = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            List<CoarseNode> nodes = candidates.get(i);
            int longest = 0;
            for (int n = 0; n < nodes.size(); n++) {
                longest = Math.max(longest, before.get(i)[n] + after.get(i)[n] - 1);
            }
            Set<ComponentId> kept = new HashSet<>();
            for (int n = 0; n < nodes.size(); n++) {
                boolean sure = longest >= SURE_STEPS && before.get(i)[n] + after.get(i)[n] - 1 == longest;
                if (nodes.size() == 1 || sure) {
                    kept.add(nodes.get(n).id());
                }
            }
            ground.add(kept);
        }
        return ground;
    }

    /** For each candidate, how many steps in a row can be walked along the road to reach it, itself included. */
    private static @NotNull List<int[]> runs(@NotNull List<List<CoarseNode>> candidates) {
        List<int[]> runs = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            List<CoarseNode> nodes = candidates.get(i);
            int[] run = new int[nodes.size()];
            for (int n = 0; n < run.length; n++) {
                run[n] = 1;
                for (int p = 0; i > 0 && p < candidates.get(i - 1).size(); p++) {
                    if (linked(candidates.get(i - 1).get(p), nodes.get(n))) {
                        run[n] = Math.max(run[n], runs.get(i - 1)[p] + 1);
                    }
                }
            }
            runs.add(run);
        }
        return runs;
    }

    /** Whether two nodes touch, directly or through one between them, as when a road cuts a chunk's corner. */
    private static boolean linked(@NotNull CoarseNode a, @NotNull CoarseNode b) {
        if (a.edges().contains(b.id())) {
            return true;
        }
        if (Math.abs(a.id().chunkX() - b.id().chunkX()) != 1 || Math.abs(a.id().chunkZ() - b.id().chunkZ()) != 1) {
            return false;
        }
        return a.edges().stream().anyMatch(b.edges()::contains);
    }

    private static @NotNull List<RoadEnd> choose(@NotNull Collection<RoadEnd> found) {
        // Nobody can stop on a highway, and a closed road has something across it, so each is only used when
        // there is nothing better.
        List<RoadEnd> ordinary = found.stream().filter(end -> !end.road().highway()).toList();
        List<RoadEnd> open = ordinary.stream().filter(end -> !end.road().closed()).toList();
        List<RoadEnd> sorted = (!open.isEmpty() ? open : ordinary.isEmpty() ? found : ordinary).stream()
                .sorted(Comparator.comparingDouble(RoadEnd::walk).thenComparingInt(end -> end.road().id())).toList();
        if (sorted.isEmpty()) {
            return List.of();
        }
        double furthest = sorted.getFirst().walk() + WITHIN;
        return sorted.stream().filter(end -> end.walk() <= furthest).limit(MAX_ENDS).toList();
    }
}
