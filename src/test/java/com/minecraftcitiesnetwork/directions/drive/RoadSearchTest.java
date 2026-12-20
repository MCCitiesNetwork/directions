package com.minecraftcitiesnetwork.directions.drive;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RoadSearchTest {
    private static RoadEnd end(RoadNetwork net, int road, double along) {
        return new RoadEnd(net.roads().get(road), along, 0);
    }

    private static List<Integer> ids(RoadSearch.Found found) {
        return found.route().stretches().stream().map(s -> s.road().road().id()).toList();
    }

    /** Starts here are at least 24 blocks from a corner; nearer, the next road is a fair place to start too. */
    private static RoadSearch.Found from(RoadNetwork net, Point at, Point heading, RoadEnd end) {
        return RoadSearch.find(net, RoadSearch.starts(net, at, heading), List.of(end));
    }

    /** A 100-block square: 1 top left, 2 top right, 3 bottom right, 4 bottom left. Roads 0 to 3 run clockwise. */
    private static Roads square(String... flags) {
        return new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 100, 100).node(4, 0, 100)
                .road(1, 2, flags).road(2, 3, flags).road(3, 4, flags).road(4, 1, flags);
    }

    @Test
    void destinationBehindOnAOneWayRoadGoesRoundTheBlock() {
        RoadNetwork net = square("oneway").build();
        Assertions.assertEquals(List.of(0, 1, 2, 3, 0), ids(from(net, new Point(60, 65, 0), null, end(net, 0, 20))));
    }

    @Test
    void destinationAheadOnTheSameRoadIsDirect() {
        RoadNetwork net = square().build();
        Assertions.assertEquals(60, from(net, new Point(20, 65, 0), null, end(net, 0, 80)).route().length(), 1e-9);
    }

    @Test
    void neverTurnsBackExceptAtADeadEnd() {
        // Heading east on road 0 with the destination behind: round the square, not a U-turn at node 2.
        RoadNetwork net = square().build();
        Assertions.assertEquals(List.of(0, 1, 2, 3, 0), ids(from(net, new Point(60, 65, 0), new Point(1, 0, 0), end(net, 0, 20))));
        RoadNetwork street = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2).build();
        RoadSearch.Found back = from(street, new Point(80, 65, 0), new Point(1, 0, 0), end(street, 0, 20));
        Assertions.assertEquals(List.of(0, 0), ids(back));
        Assertions.assertEquals(20 + 60 + 80, back.cost(), 1e-9);
    }

    @Test
    void itTurnsBackWhereEveryOtherRoadIsClosed() {
        // Heading east with the destination behind; past node 2 there are only bollards.
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 200, 0).node(4, 100, 100)
                .road(1, 2).road(2, 3, "closed").road(2, 4, "closed").road(3, 4).build();
        Assertions.assertEquals(List.of(0, 0), ids(from(net, new Point(60, 65, 0), new Point(1, 0, 0), end(net, 0, 20))));
    }

    @Test
    void aClosedRoadIsOnlyTheLastResort() {
        Roads roads = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 200, 0).road(1, 2).road(2, 3, "closed");
        RoadNetwork only = roads.build();
        Assertions.assertEquals(List.of(0, 1), ids(from(only, new Point(40, 65, 0), null, end(only, 1, 100))));
        RoadNetwork round = roads.node(4, 100, 400).node(5, 200, 400).node(6, 300, 0)
                .road(2, 4).road(4, 5).road(5, 3).road(3, 6).build();
        Assertions.assertEquals(List.of(0, 2, 3, 4, 5), ids(from(round, new Point(40, 65, 0), null, end(round, 5, 50))));
    }

    @Test
    void loopRoadTurnsACarRound() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2)
                .via(2, 2, List.of(new Point(130, 64, -20), new Point(130, 64, 20))).build();
        Assertions.assertEquals(List.of(0, 1, 0), ids(from(net, new Point(60, 65, 0), new Point(1, 0, 0), end(net, 0, 20))));
    }

    @Test
    void fewerTurnsWinWhenLengthsAreClose() {
        // From 2 to 3: 110 blocks round three sides of a box, or 117 along a gentle curve.
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 200, 0).node(4, 300, 0)
                .node(5, 100, 5).node(6, 200, 5)
                .road(1, 2).via(2, 3, List.of(new Point(150, 64, -30))).road(2, 5).road(5, 6).road(6, 3).road(3, 4).build();
        Assertions.assertEquals(List.of(0, 1, 5), ids(from(net, new Point(50, 65, 0), new Point(1, 0, 0), end(net, 5, 50))));
    }

    @Test
    void aConfirmedRoadBeatsAGuessedOne() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 200, 0).node(4, 300, 0)
                .road(1, 2).road(2, 3, "guessed").via(2, 3, List.of(new Point(150, 64, 40))).road(3, 4).build();
        Assertions.assertEquals(List.of(0, 2, 3), ids(from(net, new Point(10, 65, 0), null, end(net, 3, 50))));
    }

    @Test
    void heightTellsTheBridgeFromTheRoadUnderIt() {
        RoadNetwork net = new Roads().node(1, -100, 64, 0).node(2, 100, 64, 0)
                .node(3, 0, 76, -100).node(4, 0, 76, 100).road(1, 2).road(3, 4).build();
        Assertions.assertEquals(Set.of(0), roads(RoadSearch.starts(net, new Point(2, 65, 2), null)));
        Assertions.assertEquals(Set.of(1), roads(RoadSearch.starts(net, new Point(2, 77, 2), null)));
    }

    @Test
    void aMovingPlayerKeepsTheirDirection() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2).build();
        List<RoadPosition> west = RoadSearch.starts(net, new Point(50, 65, 2), new Point(-3, 0, 0));
        Assertions.assertEquals(1, west.size());
        Assertions.assertFalse(west.getFirst().road().forward());
        RoadNetwork oneway = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2, "oneway").build();
        Assertions.assertEquals(1, RoadSearch.starts(oneway, new Point(50, 65, 2), new Point(-3, 0, 0)).size());
    }

    @Test
    void theRoadThePlayerIsOnRulesOutTheOthersNearby() {
        // Just past the junction with road 1, which is behind them.
        Assertions.assertEquals(Set.of(0), roads(RoadSearch.starts(square().build(), new Point(80, 65, 2), new Point(-1, 0, 0))));
        Assertions.assertEquals(Set.of(0, 1), roads(RoadSearch.starts(square().build(), new Point(84, 65, -16), null)));
    }

    @Test
    void tooFarFromAnyRoadHasNoStart() {
        Assertions.assertTrue(RoadSearch.starts(square().build(), new Point(50, 65, -25), null).isEmpty());
    }

    @Test
    void noWayThereIsNull() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 500, 0).node(4, 600, 0)
                .road(1, 2).road(3, 4).build();
        Assertions.assertNull(from(net, new Point(50, 65, 0), null, end(net, 1, 50)));
    }

    @Test
    void aShorterWalkCanWinOverAShorterDrive() {
        RoadNetwork net = square().build();
        List<RoadPosition> start = RoadSearch.starts(net, new Point(0, 65, 50), null);
        RoadEnd far = new RoadEnd(net.roads().get(0), 60, 5);
        RoadEnd near = new RoadEnd(net.roads().get(0), 40, 30);
        Assertions.assertEquals(5, RoadSearch.find(net, start, List.of(near, far)).route().walk());
    }

    /** Compares the cost with trying every way there, in the same terms: directed roads, and turning back only where nothing else is open. */
    @Test
    void matchesTryingEveryWay() {
        Random random = new Random(42);
        int found = 0;
        for (int run = 0; run < 300; run++) {
            Roads roads = new Roads();
            for (int n = 0; n < 5; n++) roads.node(n, random.nextInt(200), random.nextInt(200));
            for (int r = 0; r < 7; r++) {
                int a = random.nextInt(5);
                int b = (a + 1 + random.nextInt(4)) % 5;
                roads.road(a, b, random.nextInt(3) == 0 ? "oneway" : random.nextInt(3) == 0 ? "guessed"
                        : random.nextInt(3) == 0 ? "closed" : "plain");
            }
            RoadNetwork net = roads.build();
            DirectedRoad first = net.directed().get(random.nextInt(net.directed().size()));
            double along = first.length() * random.nextDouble();
            RoadPosition start = new RoadPosition(first, along, 3, first.line().at(along));
            Road target = net.roads().get(random.nextInt(7));
            RoadEnd end = new RoadEnd(target, target.line().length() * random.nextDouble(), 4);
            double expected = new EveryWay(net, end).best(start);
            RoadSearch.Found actual = RoadSearch.find(net, List.of(start), List.of(end));
            if (Double.isInfinite(expected)) {
                Assertions.assertNull(actual, "run " + run);
            } else {
                found++;
                Assertions.assertEquals(expected, actual.cost(), 1e-6, "run " + run);
            }
        }
        Assertions.assertTrue(found > 150, "only " + found + " networks had a route");
    }

    private static final class EveryWay {
        private final RoadNetwork net;
        private final RoadEnd end;
        private double best = Double.POSITIVE_INFINITY;

        EveryWay(RoadNetwork net, RoadEnd end) { this.net = net; this.end = end; }

        double best(RoadPosition start) {
            DirectedRoad r = start.road();
            double target = endOn(r);
            if (target >= start.along()) best = start.offset() + (target - start.along()) * rate(r) + 2 * end.walk();
            go(r, start.offset() + (r.length() - start.along()) * rate(r), new HashSet<>(Set.of(r.index())));
            return best;
        }

        private void go(DirectedRoad at, double cost, Set<Integer> used) {
            List<DirectedRoad> ways = net.leaving(at.end());
            for (DirectedRoad next : ways) {
                boolean back = next == net.reverse(at);
                if (back && ways.stream().anyMatch(w -> w != next && !w.road().closed())) continue;
                Point in = at.line().heading(at.length() - 12, at.length());
                Point out = next.line().heading(0, 12);
                boolean sharp = Math.abs(Angles.between(in.x(), in.z(), out.x(), out.z())) >= 60;
                double c = cost + (back ? 60 : sharp ? 15 : 0);
                if (c >= best) continue;
                double target = endOn(next);
                if (target >= 0) best = Math.min(best, c + target * rate(next) + 2 * end.walk());
                if (used.add(next.index())) {
                    go(next, c + next.length() * rate(next), used);
                    used.remove(next.index());
                }
            }
        }

        private double endOn(DirectedRoad r) {
            return r.road() != end.road() ? -1 : r.forward() ? end.along() : r.length() - end.along();
        }

        private static double rate(DirectedRoad r) { return r.road().closed() ? 20 : r.road().guessed() ? 1.5 : 1; }
    }

    private static Set<Integer> roads(List<RoadPosition> positions) {
        return positions.stream().map(p -> p.road().road().id()).collect(Collectors.toSet());
    }
}
