package com.minecraftcitiesnetwork.directions.drive;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LaneAheadTest {
    /** East for 100, then south. */
    private static final Line LANE = new Line(List.of(new Point(0, 64, 0), new Point(100, 64, 0), new Point(100, 64, 100)));

    /** How far a car 2.2 wide and 2 from middle to nose, at (20, 0), can go: 60 blocks are looked at. */
    private static double clear(Obstacle... obstacles) {
        return LaneAhead.clear(LANE, 20, 2, 60, 1.1, List.of(obstacles));
    }

    private static Obstacle at(double x, double y, double z, double radius) {
        return new Obstacle(new Point(x, y, z), radius);
    }

    @Test
    void theDistanceIsFromTheNoseToTheNearestSide() {
        Assertions.assertEquals(17, clear(at(60, 64, 0, 1), at(40, 64, 0, 1)), 1e-9);
        Assertions.assertEquals(Double.POSITIVE_INFINITY, clear());
    }

    @Test
    void whatIsBesideTheLaneIsNotInIt() {
        Assertions.assertEquals(Double.POSITIVE_INFINITY, clear(at(40, 64, 3, 1.1)), "an oncoming car on a street 6 wide");
        Assertions.assertTrue(clear(at(40, 64, 2, 1.1)) < 20);
        Assertions.assertEquals(Double.POSITIVE_INFINITY, clear(at(40, 64, 2, 0.3)), "somebody on the pavement");
    }

    @Test
    void itLooksRoundTheCorner() {
        Assertions.assertEquals(47, LaneAhead.clear(LANE, 60, 2, 60, 1.1, List.of(at(100, 64, 10, 1))), 1e-9);
    }

    @Test
    void whatIsBehindTheNoseOrOnABridgeOrTooFarDoesNotCount() {
        Assertions.assertEquals(Double.POSITIVE_INFINITY, clear(at(21, 64, 1, 0.3), at(10, 64, 0, 1), at(40, 70, 0, 1), at(95, 64, 0, 1)));
    }

    @Test
    void aVehicleIsARowOfCirclesAlongIt() {
        // A lorry 12 long and 2.4 wide across the road, its middle 5 to the south.
        List<Obstacle> lorry = Obstacle.vehicle(new Point(50, 64, 5), new Point(0, 0, 1), 6, 6, 1.2);
        Assertions.assertTrue(LaneAhead.clear(LANE, 20, 2, 60, 1.1, lorry) < 30);
        // The same lorry along the road, in the other lane.
        Assertions.assertEquals(Double.POSITIVE_INFINITY, LaneAhead.clear(LANE, 20, 2, 60, 1.1,
                Obstacle.vehicle(new Point(50, 64, 5), new Point(1, 0, 0), 6, 6, 1.2)));
        // One whose stand is at its tail.
        double from = LaneAhead.clear(LANE, 20, 2, 60, 1.1, Obstacle.vehicle(new Point(50, 64, 0), new Point(-1, 0, 0), 10, 1, 1.2));
        Assertions.assertEquals(40 - 22, from, 0.6);
    }
}
