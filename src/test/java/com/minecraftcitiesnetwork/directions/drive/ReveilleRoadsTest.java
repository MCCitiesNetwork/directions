package com.minecraftcitiesnetwork.directions.drive;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks on the road data itself, with routes between 200 pairs of junctions. */
class ReveilleRoadsTest {
    private static RoadNetwork net;

    @BeforeAll
    static void load() throws Exception {
        try (Reader in = Files.newBufferedReader(Path.of("road-network/Reveille.json"))) {
            net = RoadNetworkReader.read(in);
        }
    }

    private record Trip(RoadPosition start, RoadEnd end) {}

    private static List<Trip> trips() {
        Random random = new Random(7);
        List<Trip> trips = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            DirectedRoad from = net.directed().get(random.nextInt(net.directed().size()));
            Road to = net.roads().get(random.nextInt(net.roads().size()));
            trips.add(new Trip(new RoadPosition(from, 0, 0, from.line().at(0)), new RoadEnd(to, to.line().length() / 2, 0)));
        }
        return trips;
    }

    @Test
    void thereIsARouteWhereverTheOneWayStreetsAllowOne() {
        int routes = 0;
        for (Trip trip : trips()) {
            RoadSearch.Found found = RoadSearch.find(net, List.of(trip.start()), List.of(trip.end()));
            boolean reachable = reachable(trip.start().road()).stream().anyMatch(r -> r.road() == trip.end().road());
            assertEquals(reachable, found != null, () -> "road " + trip.start().road().road().id() + " to " + trip.end().road().id());
            if (found == null) continue;
            routes++;
            DirectedRoad previous = null;
            for (RoadRoute.Stretch stretch : found.route().stretches()) {
                assertTrue(stretch.road().forward() || !stretch.road().road().oneway());
                if (previous != null) assertEquals(previous.end(), stretch.road().start());
                previous = stretch.road();
            }
        }
        assertTrue(routes >= 190, "only " + routes + " of 200 trips have a route");
    }

    /** Follows every road leaving each junction, and turns back only at a dead end, as the search does. */
    private static Set<DirectedRoad> reachable(DirectedRoad start) {
        Set<DirectedRoad> seen = new HashSet<>(Set.of(start));
        Deque<DirectedRoad> queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            DirectedRoad at = queue.poll();
            List<DirectedRoad> ways = net.leaving(at.end());
            for (DirectedRoad next : ways) {
                if ((ways.size() == 1 || next != net.reverse(at)) && seen.add(next)) queue.add(next);
            }
        }
        return seen;
    }

    @Test
    void eachSearchTakesUnderFiveMilliseconds() {
        List<Trip> trips = trips();
        for (int warmUp = 0; warmUp < 5; warmUp++) trips.forEach(ReveilleRoadsTest::time);
        for (Trip trip : trips) {
            // The fastest of five: the slower ones measure whatever else the machine is doing.
            long nanos = IntStream.range(0, 5).mapToLong(i -> time(trip)).min().orElseThrow();
            assertTrue(nanos < 5_000_000, "took " + nanos / 1e6 + " ms");
        }
    }

    private static long time(Trip trip) {
        long start = System.nanoTime();
        RoadSearch.find(net, List.of(trip.start()), List.of(trip.end()));
        return System.nanoTime() - start;
    }
}
