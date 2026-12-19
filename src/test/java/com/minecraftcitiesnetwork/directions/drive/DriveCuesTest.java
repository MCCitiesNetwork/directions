package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.Bounds;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DriveCuesTest {
    /** East for 400, right for 30, left for 400: two turns close together. Side roads make both real junctions. */
    private final RoadNetwork net = new Roads().node(1, 0, 0).node(2, 400, 0).node(3, 400, 30).node(4, 800, 30)
            .node(5, 500, 0).node(6, 400, 130)
            .road(1, 2).road(2, 3).road(3, 4).road(2, 5).road(3, 6).build();
    private final DrivePolicy policy = new DrivePolicy(net, new Bounds(690, 60, 40, 700, 70, 50), n -> { });
    private final DriveCues cues = new DriveCues();
    private final List<DriveCues.Cue> said = new ArrayList<>();
    private long now = 1_000_000;

    private void tick(Point at) {
        now += 50;
        policy.tick(now, at);
        DriveReadout readout = DriveReadout.of(policy, DriveSettings.DEFAULTS, at, new Point(1, 0, 0), new Point(695, 65, 45), 20);
        DriveCues.Cue cue = cues.next(now, policy, readout);
        if (cue != null) {
            said.add(cue);
        }
    }

    private void drive() {
        policy.ends(List.of(new RoadEnd(net.roads().get(2), 295, 10)));
        double driven = 0;
        tick(new Point(50, 65, 0));
        while (policy.state() == DrivePolicy.State.FOLLOWING) {
            tick(policy.route().lanePoint(driven += 1));
        }
    }

    @Test
    void saysTheRouteEachTurnAndTheEndOnce() {
        drive();
        assertEquals(4, said.size(), said.toString());
        assertTrue(assertInstanceOf(DriveCues.Cue.Route.class, said.get(0)).first());
        DriveCues.Cue.Coming right = assertInstanceOf(DriveCues.Cue.Coming.class, said.get(1));
        assertEquals(TurnKind.TURN_RIGHT, right.turn().kind());
        DriveCues.Cue.Coming left = assertInstanceOf(DriveCues.Cue.Coming.class, said.get(2));
        assertEquals(TurnKind.TURN_LEFT, left.turn().kind());
        assertInstanceOf(DriveCues.Cue.Arriving.class, said.get(3));
    }

    @Test
    void aNewRouteToTheSameTurnDoesNotRepeatIt() {
        policy.ends(List.of(new RoadEnd(net.roads().get(2), 295, 10)));
        tick(new Point(370, 65, 0));
        tick(new Point(371, 65, 0));
        assertEquals(2, said.size(), said.toString());
        for (int i = 0; i < 25; i++) {
            tick(new Point(371, 65, -20));                        // beside the road: searches again after a second
        }
        assertEquals(2, said.size(), said.toString());
    }

    @Test
    void theSameRouteFoundAgainIsNotNews() {
        policy.ends(List.of(new RoadEnd(net.roads().get(2), 295, 10)));
        // Near enough to join the road, too far off to be on it: it searches again every second.
        for (int i = 0; i < 400; i++) {
            tick(new Point(50, 65, -18));
        }
        assertEquals(1, said.size(), said.toString());
        // Nor is it further along the same way.
        for (int i = 0; i < 400; i++) {
            tick(new Point(200, 65, -18));
        }
        assertEquals(1, said.size(), said.toString());
    }

    @Test
    void laterRoutesAreCalledNew() {
        policy.ends(List.of(new RoadEnd(net.roads().get(2), 295, 10)));
        tick(new Point(50, 65, 0));
        now += 6000;
        tick(new Point(450, 65, 0));                             // a teleport to another road, so a new route
        assertEquals(2, said.size(), said.toString());
        assertFalse(assertInstanceOf(DriveCues.Cue.Route.class, said.get(1)).first());
    }
}
