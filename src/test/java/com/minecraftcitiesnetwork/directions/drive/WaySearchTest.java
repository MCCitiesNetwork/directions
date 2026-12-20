package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class WaySearchTest {
    private static final AutopilotVehicle CAR = new AutopilotVehicle(1, 8, 0.04, 2.3, 2.3, 1.12);
    private static final Point EAST = new Point(1, 0, 0);

    /** East along z 0.5 for 40 blocks, on a road that high at its end. */
    private static List<Point> line(double end) {
        List<Point> line = new ArrayList<>();
        for (int x = 0; x <= 40; x++) line.add(new Point(x + 0.5, x < 20 ? 64 : end, 0.5));
        return line;
    }

    private static List<Point> find(RoadBlocks blocks, double end) {
        List<Point> line = line(end);
        WaySearch.Way way = new WaySearch(new BlockPatch(blocks, line, 11), CAR).find(line.getFirst(), EAST, line);
        return way == null ? null : way.points();
    }

    private static void assertFits(RoadBlocks blocks, List<Point> way) {
        VehicleBody body = new VehicleBody(blocks, CAR, 0);
        double floor = way.getFirst().y();
        for (int i = 1; i < way.size() - 1; i++) {
            Point a = way.get(i - 1);
            Point b = way.get(i + 1);
            double length = a.distanceTo(b.x(), b.z());
            floor = body.stand(way.get(i).x(), way.get(i).z(), (b.x() - a.x()) / length, (b.z() - a.z()) / length, floor);
            Assertions.assertFalse(Double.isNaN(floor), "does not fit at " + way.get(i));
        }
    }

    @Test
    void itGoesStraightWhereNothingIsInTheWay() {
        List<Point> way = find(new LaneFitterTest.Yard(), 64);
        Assertions.assertTrue(way.stream().allMatch(p -> Math.abs(p.z() - 0.5) < 0.3));
        Assertions.assertEquals(40.5, way.getLast().x(), 1);
    }

    @Test
    void itWeavesBetweenStaggeredWalls() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -1; z < 20; z++) yard.put(12, 64, z, 1.5);
        for (int z = -20; z < 1; z++) yard.put(23, 64, z, 1.5);
        assertFits(yard, find(yard, 64));
    }

    @Test
    void itSaysWhetherThereIsRoomToSpare() {
        AutopilotVehicle wide = new AutopilotVehicle(1, 8, 0.04, 2.3, 2.3, 1.4);
        for (int north : new int[] {-2, -3}) {
            // 3 or 4 blocks between the walls, for a vehicle 2.8 wide.
            LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
            for (int x = 8; x < 30; x++) {
                for (int out = 0; out < 10; out++) yard.put(x, 64, north - out, 1.5).put(x, 64, 2 + out, 1.5);
            }
            List<Point> line = line(64);
            WaySearch.Way way = new WaySearch(new BlockPatch(yard, line, 11), wide).find(line.getFirst(), EAST, line);
            Assertions.assertNotNull(way);
            Assertions.assertEquals(north == -3, way.isRoomy());
        }
    }

    @Test
    void thereIsNoWayThroughAWallRightAcross() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -20; z < 20; z++) yard.put(20, 64, z, 1.5);
        Assertions.assertNull(find(yard, 64));
    }

    @Test
    void itDoesNotLeaveTheRoadBySteps() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -20; z < 20; z++) {
            for (int x = 8; x < 30; x++) {
                yard.put(x, 64, z, 1);
                if (x >= 14 && x < 24) yard.put(x, 65, z, 1);
            }
        }
        Assertions.assertNull(find(yard, 64));
    }

    @Test
    void itDoesNotEndUnderTheRoad() {
        // The ground goes on level, and the road it is for is 6 higher.
        Assertions.assertNull(find(new LaneFitterTest.Yard(), 70));
    }
}
