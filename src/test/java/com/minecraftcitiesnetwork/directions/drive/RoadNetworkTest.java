package com.minecraftcitiesnetwork.directions.drive;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RoadNetworkTest {
    private final RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 100, 100)
            .road(1, 2).road(2, 3, "oneway").build();

    @Test
    void aOneWayRoadLeavesOnlyItsStart() {
        Assertions.assertEquals(2, net.leaving(2).size());               // back to 1, on to 3
        Assertions.assertTrue(net.leaving(3).isEmpty());
        Assertions.assertNull(net.reverse(net.directions(net.roads().get(1)).getFirst()));
    }

    @Test
    void reversingTwiceGivesTheSameRoad() {
        DirectedRoad there = net.leaving(1).getFirst();
        Assertions.assertSame(there, net.reverse(net.reverse(there)));
    }

    @Test
    void nearGivesEachDirectionItsOwnDistanceAlong() {
        List<RoadPosition> near = net.near(30, 4, 24);
        Assertions.assertEquals(2, near.size());
        Assertions.assertEquals(Set.of(30.0, 70.0), near.stream().map(RoadPosition::along).collect(Collectors.toSet()));
        Assertions.assertEquals(4, near.getFirst().offset(), 1e-9);
    }

    @Test
    void nearestHasNoLimit() { Assertions.assertEquals(1, net.nearest(100, 900).road().road().id()); }

    @Test
    void aLoopRoadLeavesItsJunctionBothWays() {
        RoadNetwork loop = new Roads().node(1, 0, 0)
                .via(1, 1, List.of(new Point(50, 64, 0), new Point(50, 64, 50))).build();
        Assertions.assertEquals(2, loop.leaving(1).size());
    }
}
