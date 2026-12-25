package com.minecraftcitiesnetwork.directions.drive;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RoadRouteTest {
    /** Out along z=0, round the end and back along z=20: it passes 20 blocks from itself. */
    private final RoadNetwork net = new Roads().node(1, 0, 0).node(2, 300, 0).node(3, 300, 20).node(4, 0, 20)
            .road(1, 2).road(2, 3).road(3, 4, "oneway").build();
    private final RoadRoute route = new RoadRoute(net, List.of(
            net.leaving(1).getFirst(), to(net, 2, 3), to(net, 3, 4)), 50, 250, 30);

    static DirectedRoad to(RoadNetwork net, int from, int to) {
        return net.leaving(from).stream().filter(r -> r.end() == to).findFirst().orElseThrow();
    }

    @Test
    void startsAndEndsPartWayAlongRoads() {
        Assertions.assertEquals(250 + 20 + 250, route.length(), 1e-9);
        Assertions.assertEquals(new Point(50, 64, 0), route.line().at(0));
        Assertions.assertEquals(new Point(50, 64, 20), route.line().at(route.length()));
        Assertions.assertEquals(route.length() - 100, route.remaining(100), 1e-9);
    }

    @Test
    void doesNotJumpToALaterPartOfTheRouteNearby() {
        // Nearer to the way back (z=20), but the player is on the way out.
        Assertions.assertEquals(50, route.nearest(48, 100, 12, new Point(1, 0, 0)).along(), 1e-9);
    }

    @Test
    void theDirectionDrivenTellsTheWayOutFromTheWayBack() {
        // Out along a dead end 100 long and back again, so that each place on it is on the route twice.
        RoadNetwork end = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2).build();
        List<DirectedRoad> both = end.directions(end.roads().getFirst());
        RoadRoute back = new RoadRoute(end, both, 0, 100, 0);
        Point east = new Point(1, 0, 0);
        Point west = new Point(-1, 0, 0);
        Assertions.assertEquals(80, back.nearest(79, 80, 2, east).along(), 1e-9);
        Assertions.assertEquals(80, back.nearest(79, 80, 2, null).along(), 1e-9);
        Assertions.assertEquals(80, back.nearest(79, 80, 2, new Point(0, 0, 1)).along(), 1e-9);
        Assertions.assertEquals(100, back.nearest(99, 104, 0, east).along(), 1e-9);
        Assertions.assertEquals(120, back.nearest(79, 80, 2, west).along(), 1e-9);
        Assertions.assertEquals(121, back.nearest(120, 79, 2, null).along(), 1e-9);
        Assertions.assertEquals(79, back.nearest(120, 79, 2, east).along(), 1e-9);
    }

    @Test
    void twoWayRoadsUseTheRightHandLane() {
        Assertions.assertEquals(new Point(60, 64, 2.5), route.lanePoint(10));      // eastbound: right is south
    }

    @Test
    void aVehicleKeepsFromTheEdgeButOnItsOwnSide() {
        // The road is 10 wide, so its edge is 5 from the middle.
        Assertions.assertEquals(1.84, route.lanePoint(10, 1.16).z(), 1e-9);
        Assertions.assertEquals(2.1, route.lanePoint(10, 1.8).z(), 1e-9);
        Assertions.assertEquals(2.5, route.lanePoint(10, 0.4).z(), 1e-9);
        Assertions.assertEquals(20, route.lanePoint(400, 1.16).z(), 1e-9);
    }

    @Test
    void oneWayRoadsUseTheCentre() { Assertions.assertEquals(20, route.lanePoint(400).z(), 1e-9); }

    @Test
    void theLaneIsNeverMoreThanFourFromTheCentre() {
        Road wide = new Road(0, 1, 2, false, 40, false, false, false, false, null,
                new Line(List.of(new Point(0, 64, 0), new Point(100, 64, 0))));
        RoadNetwork n = new RoadNetwork(List.of(wide));
        Assertions.assertEquals(4, new RoadRoute(n, List.of(n.leaving(1).getFirst()), 0, 100, 0).lanePoint(50).z(), 1e-9);
    }

    @Test
    void aMeasuredLaneIsDrivenWhateverTheVehicle() {
        // A road divided down its middle: each way has its own carriageway, found in the blocks.
        Road divided = new Road(0, 1, 2, false, 7, false, false, false, false, new Road.Lanes(2.25, 1.5),
                new Line(List.of(new Point(0, 64, 0), new Point(100, 64, 0))));
        RoadNetwork n = new RoadNetwork(List.of(divided));
        RoadRoute east = new RoadRoute(n, List.of(n.leaving(1).getFirst()), 0, 100, 0);
        RoadRoute west = new RoadRoute(n, List.of(n.leaving(2).getFirst()), 0, 100, 0);
        Assertions.assertEquals(2.25, east.lanePoint(50, 1.16).z(), 1e-9);
        Assertions.assertEquals(2.25, east.lanePoint(50, 0.4).z(), 1e-9);
        Assertions.assertEquals(-1.5, west.lanePoint(50, 1.16).z(), 1e-9);
    }
}
