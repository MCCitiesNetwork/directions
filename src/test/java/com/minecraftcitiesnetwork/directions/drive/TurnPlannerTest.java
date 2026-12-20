package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TurnPlannerTest {
    /** Arrives eastwards at (100, 0), then leaves at {@code degrees} to the right of ahead. */
    private static List<Turn> junction(double degrees, double... others) {
        Roads roads = new Roads().node(1, 0, 0).node(2, 100, 0);
        roads.node(3, 100 + 100 * Math.cos(Math.toRadians(degrees)), 100 * Math.sin(Math.toRadians(degrees)));
        roads.road(1, 2).road(2, 3);
        for (int i = 0; i < others.length; i++) {
            roads.node(10 + i, 100 + 100 * Math.cos(Math.toRadians(others[i])), 100 * Math.sin(Math.toRadians(others[i])));
            roads.road(2, 10 + i);
        }
        return turns(roads.build(), 1, 2, 3);
    }

    private static List<Turn> turns(RoadNetwork net, int... nodes) {
        List<DirectedRoad> path = new ArrayList<>();
        for (int i = 1; i < nodes.length; i++) {
            path.add(RoadRouteTest.to(net, nodes[i - 1], nodes[i]));
        }
        return new RoadRoute(net, path, 0, path.getLast().length(), 0).turns();
    }

    @ParameterizedTest
    @CsvSource({"90, TURN_RIGHT", "-90, TURN_LEFT", "61, TURN_RIGHT", "149, TURN_RIGHT", "45, BEAR_RIGHT",
            "-45, BEAR_LEFT", "26, BEAR_RIGHT", "160, U_TURN", "-170, U_TURN"})
    void theAngleChoosesTheInstruction(double degrees, TurnKind kind) {
        Assertions.assertEquals(List.of(new Turn(100, 100, kind, 0)), junction(degrees, -120));
    }

    @Test
    void straightOnSaysNothing() { Assertions.assertEquals(List.of(), junction(0, 90, -90)); }

    @Test
    void aForkSaysWhichSideToKeep() {
        Assertions.assertEquals(TurnKind.KEEP_LEFT, junction(-10, 20).getFirst().kind());
        Assertions.assertEquals(TurnKind.KEEP_RIGHT, junction(10, -20).getFirst().kind());
    }

    @Test
    void aBendWithNoOtherRoadSaysNothing() { Assertions.assertEquals(List.of(), junction(90)); }

    @Test
    void turningBackAtADeadEndIsAUTurn() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2).build();
        Assertions.assertEquals(TurnKind.U_TURN, turns(net, 1, 2, 1).getFirst().kind());
    }

    @Test
    void anOffsetCrossingIsOneStraightMove() {
        // East to (100,0), 10 south to (100,10), east again, with a side road at each junction.
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 100, 10).node(4, 200, 10)
                .node(5, 100, -100).node(6, 100, 110).road(1, 2).road(2, 3).road(3, 4).road(2, 5).road(3, 6).build();
        Assertions.assertEquals(List.of(), turns(net, 1, 2, 3, 4));
        Assertions.assertEquals(List.of(new Turn(100, 110, TurnKind.TURN_RIGHT, 0)), turns(net, 1, 2, 3, 6));
    }

    /** Anticlockwise ring of radius 20 round (0,0). In from the west; exits are counted from there. */
    private static RoadNetwork roundabout(String southFlag) {
        Roads r = new Roads().node(1, -120, 0).node(2, -20, 0).node(3, 0, 20).node(4, 20, 0).node(5, 0, -20)
                .node(13, 0, 120).node(14, 120, 0).node(15, 0, -120)
                .road(1, 2).road(2, 3, "oneway", "roundabout").road(3, 4, "oneway", "roundabout")
                .road(4, 5, "oneway", "roundabout").road(5, 2, "oneway", "roundabout").road(4, 14).road(5, 15);
        if (southFlag.equals("arriveOnly")) r.road(13, 3, "oneway"); else r.road(3, 13);
        return r.build();
    }

    @Test
    void exitsAreCountedFromWhereYouEnter() {
        RoadNetwork net = roundabout("twoWay");
        Assertions.assertEquals(1, turns(net, 1, 2, 3, 13).getFirst().exit());
        List<Turn> second = turns(net, 1, 2, 3, 4, 14);
        Assertions.assertEquals(1, second.size());
        Assertions.assertEquals(TurnKind.ROUNDABOUT, second.getFirst().kind());
        Assertions.assertEquals(2, second.getFirst().exit());
        Assertions.assertEquals(100, second.getFirst().at(), 1e-9);
    }

    @Test
    void aRoadYouCanOnlyArriveByIsNotAnExit() {
        Assertions.assertEquals(1, turns(roundabout("arriveOnly"), 1, 2, 3, 4, 14).getFirst().exit());
    }

    @Test
    void goingAllTheWayRoundLeavesByTheLastExit() {
        Assertions.assertEquals(4, turns(roundabout("twoWay"), 1, 2, 3, 4, 5, 2, 1).getFirst().exit());
    }
}
