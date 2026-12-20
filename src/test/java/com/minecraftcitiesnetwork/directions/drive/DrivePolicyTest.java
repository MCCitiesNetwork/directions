package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.Bounds;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DrivePolicyTest {
    /** Road 0 runs east from (0,0) to (600,0). Road 1 goes south from its end to (600,600). */
    private final RoadNetwork net = new Roads().node(1, 0, 0).node(2, 600, 0).node(3, 600, 600)
            .road(1, 2).road(2, 3).build();
    private long now = 1_000_000;
    private final List<Long> searches = new ArrayList<>();
    private final DrivePolicy policy = new DrivePolicy(net, new Bounds(610, 60, 290, 620, 70, 310), n -> searches.add(now));

    private void ends() { policy.ends(List.of(new RoadEnd(net.roads().get(1), 300, 10))); }

    private void tick(double x, double z) {
        now += 50;
        policy.tick(now, new Point(x, 65, z));
    }

    /** Moves in a straight line at one block a tick, 20 a second. */
    private void move(double x1, double z1, double x2, double z2) {
        double length = Math.hypot(x2 - x1, z2 - z1);
        for (int i = 1; i <= length; i++) tick(x1 + (x2 - x1) * i / length, z1 + (z2 - z1) * i / length);
    }

    @Test
    void waitsForTheEnds() {
        tick(50, 0);
        Assertions.assertEquals(DrivePolicy.State.WAITING, policy.state());
        ends();
        tick(50, 0);
        Assertions.assertEquals(DrivePolicy.State.FOLLOWING, policy.state());
        Assertions.assertEquals(550 + 300, policy.route().length(), 1e-9);
    }

    @Test
    void measuresSpeedOverHalfASecond() {
        ends();
        move(50, 0, 70, 0);
        Assertions.assertEquals(20, policy.speed(), 0.1);
        Assertions.assertEquals(20, policy.along(), 1.1);
    }

    @Test
    void staysOnTheRouteWithinTheWidthOfTheRoad() {
        ends();
        tick(50, 0);
        move(50, 12, 150, 12);
        Assertions.assertEquals(1, searches.size());
    }

    @Test
    void searchesAgainAfterASecondOffTheRoute() {
        ends();
        move(50, 0, 100, 0);
        for (int i = 0; i < 19; i++) tick(100, 20);
        Assertions.assertEquals(1, searches.size());
        for (int i = 0; i < 3; i++) tick(100, 20);
        Assertions.assertEquals(2, searches.size());
    }

    @Test
    void searchesAgainAfterDrivingBackwards() {
        ends();
        move(50, 0, 200, 0);
        move(200, 0, 180, 0);
        Assertions.assertEquals(1, searches.size());
        move(180, 0, 150, 0);
        Assertions.assertEquals(2, searches.size());
    }

    /** Out along a dead end 600 long and back to near its start. */
    private DrivePolicy deadEnd() {
        RoadNetwork street = new Roads().node(1, 0, 0).node(2, 600, 0).road(1, 2).build();
        DrivePolicy there = new DrivePolicy(street, new Bounds(90, 60, 50, 110, 70, 70), n -> searches.add(now));
        there.ends(List.of(new RoadEnd(street.roads().getFirst(), 100, 10)));
        for (int i = 0; i < 20; i++) there.tick(now += 50, new Point(380 + i, 65, 2));
        return there;
    }

    @ParameterizedTest
    @ValueSource(ints = {600, 594, 560})
    void theWayBackStartsWhereTheDriverTurnsRound(int turnsAt) {
        // Standing still, the first search may go either way: from 400 it is told to drive on first.
        DrivePolicy there = deadEnd();
        if (there.route().stretches().size() == 1) {
            // Already heading back: send it east so that it has to turn.
            for (int i = 0; i < 60; i++) there.tick(now += 50, new Point(400 + i, 65, 2));
        }
        RoadRoute route = there.route();
        Assertions.assertEquals(2, route.stretches().size());
        int searched = searches.size();
        double turn = route.turns().getFirst().at();
        double before = there.along();
        int from = (int) Math.round(600 - (turn - before));
        for (int x = from; x <= turnsAt; x++) {
            there.tick(now += 50, new Point(x, 65, 2));
            Assertions.assertTrue(there.along() >= before && there.along() <= turn, "jumped to " + there.along() + " at " + x);
            Assertions.assertEquals(TurnKind.U_TURN, route.nextTurn(there.along()).kind());
            before = there.along();
        }
        for (int i = 0; i < 40; i++) there.tick(now += 50, new Point(turnsAt, 65, 2 - i * 0.1));
        for (int x = turnsAt; x >= 120; x--) {
            there.tick(now += 50, new Point(x, 65, -2));
            if (x < turnsAt - 10) {
                Assertions.assertEquals(turn + 600 - x, there.along(), 1e-6);
                Assertions.assertNull(route.nextTurn(there.along()));
            }
        }
        Assertions.assertEquals(searched, searches.size());
        Assertions.assertEquals(DrivePolicy.State.FOLLOWING, there.state());
    }

    @Test
    void searchesAgainOnTheRoadAboveTheRoute() {
        // Road 1 crosses 12 blocks above road 0, and the ramp up to it was taken by mistake.
        RoadNetwork decks = new Roads().node(1, 0, 0).node(2, 600, 0).node(3, 600, 600)
                .node(4, 0, 76, 4).node(5, 600, 76, 4).road(1, 2).road(2, 3).road(4, 5).build();
        DrivePolicy above = new DrivePolicy(decks, new Bounds(610, 60, 290, 620, 70, 310), n -> searches.add(now));
        above.ends(List.of(new RoadEnd(decks.roads().get(1), 300, 10)));
        for (int i = 0; i < 60; i++) above.tick(now += 50, new Point(50 + i, 65, 0));
        Assertions.assertEquals(1, searches.size());
        for (int i = 0; i < 19; i++) above.tick(now += 50, new Point(110 + i, 77, 2));
        Assertions.assertEquals(1, searches.size());
        for (int i = 0; i < 3; i++) above.tick(now += 50, new Point(130 + i, 77, 2));
        Assertions.assertEquals(2, searches.size());
    }

    @Test
    void searchesAreAtLeastASecondApart() {
        ends();
        move(50, 0, 100, 0);
        for (int i = 0; i < 200; i++) tick(100 + i % 2 * 5, 20);
        for (int i = 1; i < searches.size(); i++) Assertions.assertTrue(searches.get(i) - searches.get(i - 1) >= 1000);
    }

    @Test
    void aTeleportSearchesAtOnce() {
        ends();
        tick(50, 0);
        tick(400, 0);
        Assertions.assertEquals(2, searches.size());
        Assertions.assertEquals(200 + 300, policy.route().length(), 1e-9);
    }

    @Test
    void offTheNetworkItNamesTheNearestRoadAndStartsWhenClose() {
        ends();
        tick(300, 60);
        Assertions.assertEquals(DrivePolicy.State.OFF_NETWORK, policy.state());
        Assertions.assertEquals(60, policy.nearestRoad().offset(), 1e-9);
        move(300, 60, 300, 20);
        Assertions.assertEquals(DrivePolicy.State.FOLLOWING, policy.state());
    }

    @Test
    void finishesNearTheEndAndLetsThePlayerLookForASpace() {
        ends();
        move(600, 200, 600, 284);
        Assertions.assertEquals(DrivePolicy.State.FOLLOWING, policy.state());
        move(600, 284, 600, 286);
        Assertions.assertEquals(DrivePolicy.State.FINISHED, policy.state());
        int before = searches.size();
        move(600, 286, 600, 480);
        move(600, 480, 600, 120);
        Assertions.assertEquals(before, searches.size());
        Assertions.assertNull(policy.route());
        move(600, 120, 600, 90);
        Assertions.assertEquals(before + 1, searches.size());
        Assertions.assertEquals(DrivePolicy.State.FOLLOWING, policy.state());
    }

    @Test
    void veryCloseNeedsNoRoad() {
        ends();
        tick(600, 280);
        Assertions.assertEquals(DrivePolicy.State.CLOSE, policy.state());
        Assertions.assertTrue(searches.isEmpty());
    }

    @Test
    void noRouteIsSaidOnceAndTriedAgain() {
        RoadNetwork split = new Roads().node(1, 0, 0).node(2, 600, 0).node(3, 600, 200).node(4, 600, 600)
                .road(1, 2).road(3, 4).build();
        DrivePolicy stuck = new DrivePolicy(split, new Bounds(610, 60, 390, 620, 70, 410), n -> searches.add(now));
        stuck.ends(List.of(new RoadEnd(split.roads().get(1), 200, 10)));
        for (int i = 0; i < 190; i++) stuck.tick(now += 50, new Point(50, 65, 0));
        Assertions.assertEquals(DrivePolicy.State.NO_ROUTE, stuck.state());
        Assertions.assertEquals(1, searches.size());
        Assertions.assertTrue(stuck.takeNoRouteMessage());
        for (int i = 0; i < 20; i++) stuck.tick(now += 50, new Point(50, 65, 0));
        Assertions.assertEquals(2, searches.size());                         // ten seconds later
        Assertions.assertFalse(stuck.takeNoRouteMessage());
    }
}
