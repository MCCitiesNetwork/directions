package com.minecraftcitiesnetwork.directions.drive;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LanePathTest {
    private static final AutopilotVehicle CAR = new AutopilotVehicle(1, 8, 0.04, 2.3, 2.3, 1.12);
    private static final Point EAST = new Point(1, 0, 0);

    private static RoadRoute road(int length) {
        RoadNetwork city = new Roads().node(0, 0, 0).node(1, length, 0).road(0, 1).build();
        DirectedRoad east = city.directions(city.roads().getFirst()).getFirst();
        return RoadSearch.find(city, List.of(new RoadPosition(east, 0, 0, east.line().at(0))),
                List.of(new RoadEnd(city.roads().getFirst(), length, 0))).route();
    }

    @Test
    void stillTurningOnAWayToTheVeryEndItLooksNoFurther() {
        RoadRoute route = road(53);
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = 0; z < 20; z++) yard.put(40, 64, z, 1.5);
        for (int z = -20; z < 0; z++) yard.put(48, 64, z, 1.5);
        LanePath path = new LanePath(route, 0, CAR, yard, Runnable::run);
        Point at = new Point(10, 64, 2.5);
        path.look(10, at, EAST, true, false);
        path.look(10, at, EAST, true, false);
        double end = path.line().length() - 2;
        Assertions.assertTrue(path.isWay(end), "the way should go on to the end");
        Point there = path.line().at(end);
        Assertions.assertDoesNotThrow(() -> path.look(end, new Point(there.x(), 64, there.z()), new Point(-1, 0, 0), true, true));
    }
}
