package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.Bounds;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Drives a car round a small city a tick at a time, obeying the guide. */
class DriveSimulationTest {
    /** Six by six junctions 100 apart; junction (column, row) is column + 10 * row. Row 2 is one-way eastwards. */
    private static final RoadNetwork CITY = city();

    private static RoadNetwork city() {
        Roads roads = new Roads();
        for (int c = 0; c < 6; c++) for (int r = 0; r < 6; r++) roads.node(c + 10 * r, c * 100, r * 100);
        for (int r = 0; r < 6; r++) for (int c = 0; c < 5; c++) roads.road(c + 10 * r, c + 1 + 10 * r, r == 2 ? "oneway" : "plain");
        for (int c = 0; c < 6; c++) for (int r = 0; r < 5; r++) roads.road(c + 10 * r, c + 10 * (r + 1));
        return roads.build();
    }

    private static final class Car {
        final DrivePolicy policy;
        final Point target;
        final double step;
        Point at = new Point(30, 65, 0);
        Point facing = new Point(1, 0, 0);
        long now;
        double driven;

        Car(double speed, int from, int to, Bounds destination) {
            step = speed / 20;
            policy = new DrivePolicy(CITY, destination, n -> { });
            target = new Point((destination.minX() + destination.maxX()) / 2.0, 65, (destination.minZ() + destination.maxZ()) / 2.0);
            Road road = CITY.roads().stream().filter(r -> r.from() == from && r.to() == to).findFirst().orElseThrow();
            policy.ends(List.of(new RoadEnd(road, 50, 10)));
            moveTo(at);
        }

        void moveTo(Point next) {
            if (next.distanceTo(at.x(), at.z()) > 1e-6) facing = new Point(next.x() - at.x(), 0, next.z() - at.z());
            at = next;
            policy.tick(now += 50, at);
        }

        /** Counts its own way along the route: at a corner, the nearest point to a lane can be slightly behind. */
        void obey() { moveTo(policy.route().lanePoint(driven += step)); }

        void straightOn() {
            double length = Math.hypot(facing.x(), facing.z());
            moveTo(new Point(at.x() + facing.x() / length * step, 65, at.z() + facing.z() / length * step));
        }

        DriveReadout.Trail trail() {
            return DriveReadout.trail(policy, DriveSettings.DEFAULTS);
        }

        DriveReadout readout() {
            return DriveReadout.of(policy, DriveSettings.DEFAULTS, at, facing, target, at.distanceTo(target.x(), target.z()));
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {8, 20, 36})
    void everyTurnIsAnnouncedInTimeAndTheCarArrives(double speed) {
        Car car = new Car(speed, 43, 44, new Bounds(345, 60, 408, 355, 70, 415));
        RoadRoute route = car.policy.route();
        assertFalse(route.turns().isEmpty());
        Map<Turn, Double> announced = new HashMap<>();
        for (int i = 0; i < 20_000 && car.policy.state() == DrivePolicy.State.FOLLOWING; i++) {
            car.obey();
            assertTrue(car.policy.route() == route || car.policy.route() == null, "searched again without a missed turn");
            DriveReadout readout = car.readout();
            if (readout.kind() == DriveReadout.Kind.TURN_IN || readout.kind() == DriveReadout.Kind.TURN_NOW) {
                announced.putIfAbsent(readout.turn(), car.policy.along());
            }
        }
        assertEquals(DrivePolicy.State.FINISHED, car.policy.state());
        double previous = 0;
        for (Turn turn : route.turns()) {
            assertTrue(announced.containsKey(turn), turn + " was never announced");
            double wanted = Math.min(Math.max(40, 5 * speed), turn.at() - previous) - 3 * car.step - 5;
            assertTrue(turn.at() - announced.get(turn) >= wanted, turn + " was announced at " + announced.get(turn));
            previous = turn.until();
        }
        assertEquals(DriveReadout.Kind.ARRIVING, car.readout().kind());
    }

    @org.junit.jupiter.api.Test
    void theTrailMarksTheTurnAndNothingElse() {
        Car car = new Car(20, 32, 42, new Bounds(208, 60, 345, 215, 70, 355));
        assertEquals(0, car.trail().turnTo() - car.trail().turnFrom(), "no turn in sight yet");
        while (car.readout().kind() != DriveReadout.Kind.TURN_IN) {
            car.obey();
        }
        while (car.readout().distance() > 30) {
            car.obey();
        }
        DriveReadout.Trail trail = car.trail();
        // Twelve blocks before the corner at (200, 0) to twenty-four after it, a point every two.
        assertEquals(18, trail.turnTo() - trail.turnFrom(), 1);
        assertEquals(188, trail.points().get(trail.turnFrom()).x(), 2.1);
        assertEquals(24, trail.points().get(trail.turnTo() - 1).z(), 2.1);
    }

    @ParameterizedTest
    @ValueSource(doubles = {8, 20, 36})
    void aMissedTurnIsReplacedWithinTwoSeconds(double speed) {
        Car car = new Car(speed, 32, 42, new Bounds(208, 60, 345, 215, 70, 355));
        RoadRoute missed = car.policy.route();
        assertEquals(1, missed.turns().size());
        while (car.readout().kind() != DriveReadout.Kind.TURN_NOW) car.obey();
        int ticksOff = 0;
        while (car.policy.route() == missed && ticksOff < 200) {
            car.straightOn();
            if (missed.nearest(car.policy.along(), car.at.x(), car.at.z(), null).distance() > 13) ticksOff++;
        }
        assertTrue(ticksOff <= 40, "took " + ticksOff + " ticks");
        assertNotNull(car.policy.route());
        assertNotEquals(TurnKind.U_TURN, car.policy.route().turns().getFirst().kind());
    }
}
