package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Refusal;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Stop;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Drives simulated vehicles: along Reveille's own roads, and into each way a drive can end. */
class DriveAutopilotTest {
    private static final double FREE = Double.POSITIVE_INFINITY;
    private static RoadNetwork reveille;

    @BeforeAll
    static void load() throws Exception {
        try (Reader in = Files.newBufferedReader(Path.of("road-network/Reveille.json"))) {
            reveille = RoadNetworkReader.read(in);
        }
    }

    private static RoadRoute route(RoadNetwork network, DirectedRoad from, double along, Road to, double end) {
        RoadSearch.Found found = RoadSearch.find(network, List.of(new RoadPosition(from, along, 0, from.line().at(along))),
                List.of(new RoadEnd(to, end, 0)));
        return found == null ? null : found.route();
    }

    private static List<RoadRoute> trips() {
        Random random = new Random(11);
        List<RoadRoute> trips = new ArrayList<>();
        while (trips.size() < 200) {
            DirectedRoad from = reveille.directed().get(random.nextInt(reveille.directed().size()));
            Road to = reveille.roads().get(random.nextInt(reveille.roads().size()));
            RoadRoute route = route(reveille, from, 0, to, to.line().length() / 2);
            if (route != null && route.length() > 100) trips.add(route);
        }
        return trips;
    }

    private static Point headingAt(RoadRoute route) {
        return route.line().heading(0, 4);
    }

    /** A road 400 long to the east, then one 200 long to the south. */
    private static RoadRoute corner() {
        RoadNetwork city = new Roads().node(0, 0, 0).node(1, 400, 0).node(2, 400, 200).node(3, 700, 0)
                .road(0, 1).road(1, 2).road(1, 3).build();
        return route(city, city.directions(city.roads().getFirst()).getFirst(), 0, city.roads().get(1), 200);
    }

    private static SimulatedVehicle car(RoadRoute route) {
        SimulatedVehicle car = new SimulatedVehicle(1.4, 0.006, 2.3);
        car.put(route.lanePoint(0), headingAt(route));
        return car;
    }

    private static AutopilotControls tick(DriveAutopilot pilot, SimulatedVehicle car, double clear) {
        AutopilotControls controls = pilot.tick(car.at, car.facing(), car.speed, clear);
        car.tick(controls);
        return controls;
    }

    // Acceleration and top speed are the Vehicles plugin's own: a tank, a fire engine, a car, its fastest car.
    @ParameterizedTest
    @CsvSource({"0.3, 0.004, 0.7", "0.8, 0.005, 0.7", "1.2, 0.006, 0.7", "1.8, 0.02, 0.7", "1.8, 0.02, 1.0", "1.8, 0.006, 1.0"})
    void itDrivesReveilleInItsLane(double maxSpeed, double acceleration, double share) {
        double worst = 0;
        double wide = 0;
        String where = "";
        long ticks = 0;
        for (RoadRoute route : trips()) {
            SimulatedVehicle car = new SimulatedVehicle(maxSpeed, acceleration, 2.3);
            car.put(route.lanePoint(0), headingAt(route));
            DriveAutopilot pilot = new DriveAutopilot(car.figures(share), RoadBlocks.UNKNOWN);
            pilot.follow(route, 0);
            double along = 0;
            int limit = (int) (route.length() / maxSpeed / share * 6) + 2000;
            int n = 0;
            for (; n < limit && !pilot.done(); n++) {
                tick(pilot, car, FREE);
                assertTrue(car.speed >= 0, "reversed");
                assertTrue(car.speed <= maxSpeed * share + acceleration, "too fast: " + car.speed);
                Line.Near near = route.line().nearest(car.at.x(), car.at.z(), 0, route.length());
                along = near.along();
                double off = near.distance() - route.widthAt(along) / 2;
                if (off > worst) {
                    worst = off;
                    where = car.at + " at speed " + car.speed + ", road " + route.widthAt(along) + " wide, " + along + " along";
                }
                if (off > 0) wide++;
                ticks++;
            }
            assertTrue(pilot.done(), "never finished a route of " + route.length() + ", at " + along);
            Stop expected = route.turns().stream().anyMatch(t -> t.kind() == TurnKind.U_TURN) ? Stop.TURN_ROUND : Stop.ARRIVED;
            assertEquals(expected, pilot.stop());
            assertEquals(0, car.speed);
            if (expected == Stop.ARRIVED) {
                assertTrue(car.at.distanceTo(route.lanePoint(route.length()).x(), route.lanePoint(route.length()).z()) <= 4,
                        "stopped " + car.at + " short of " + route.lanePoint(route.length()));
            }
        }
        System.out.printf("max %.1f acc %.3f share %.1f: furthest over the edge %.2f, over it %.3f%% of ticks%n",
                maxSpeed, acceleration, share, worst, 100.0 * wide / ticks);
        // At a few hairpins, and where the map has a short link narrower than the roads it joins.
        assertTrue(worst <= 3, "left the road by " + worst + ": " + where);
        assertTrue(wide / ticks < 0.005, "over the edge for " + wide / ticks);
    }

    @Test
    void itTakesAnOrdinaryCornerAtAUsefulSpeed() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN);
        pilot.follow(route, 0);
        double slowest = 9;
        while (car.at.z() < 40) {
            tick(pilot, car, FREE);
            if (car.at.x() > 380) slowest = Math.min(slowest, car.speed);
        }
        assertTrue(slowest * 20 > 7, "took a right angle at " + slowest * 20 + " blocks a second");
    }

    @Test
    void onAStraightItKeepsToTheRight() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN);
        pilot.follow(route, 0);
        while (car.at.x() < 370) {
            tick(pilot, car, FREE);
            assertEquals(2.5, car.at.z(), 0.3);
        }
    }

    @Test
    void itWaitsBehindSomethingAndGoesOnWhenItLeaves() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN);
        pilot.follow(route, 0);
        for (int i = 0; i < 1000 && (i < 10 || car.speed > 0); i++) tick(pilot, car, 200 - car.at.x() - car.ahead);
        assertEquals(200 - DriveAutopilot.GAP, car.at.x() + car.ahead, 1.5);
        for (int i = 0; i < 100; i++) tick(pilot, car, 200 - car.at.x() - car.ahead);
        assertNull(pilot.stop());
        for (int i = 0; i < 100; i++) tick(pilot, car, FREE);
        assertTrue(car.speed > 0);
        assertNull(pilot.stop());
    }

    @Test
    void itGivesUpBehindSomethingThatStays() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN);
        pilot.follow(route, 0);
        int waited = 0;
        while (!pilot.done()) {
            tick(pilot, car, 100 - car.at.x() - car.ahead);
            if (car.speed == 0 && car.at.x() > 50) waited++;
            assertTrue(waited < 300);
        }
        assertEquals(Stop.BLOCKED, pilot.stop());
        assertEquals(200, waited, 3);
    }

    /** Drives the corner road with these blocks on it, and fails if any comes inside the vehicle. */
    private static DriveAutopilot driveAmong(RoadBlocks blocks, int gone) {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        car.at = new Point(car.at.x(), 64, car.at.z());
        boolean[] cleared = new boolean[1];
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7),
                (x, y, z) -> cleared[0] && y >= 64 ? 0 : blocks.height(x, y, z));
        pilot.follow(route, 0);
        for (int i = 0; i < 4000 && !pilot.done(); i++) {
            cleared[0] = i >= gone;
            tick(pilot, car, FREE);
            Point facing = car.facing();
            for (double a = -car.ahead; a <= car.ahead; a += 0.23) {
                for (double side = -1.12; side <= 1.12; side += 0.28) {
                    int x = (int) Math.floor(car.at.x() + facing.x() * a - facing.z() * side);
                    int z = (int) Math.floor(car.at.z() + facing.z() * a + facing.x() * side);
                    assertTrue(cleared[0] || blocks.height(x, 64, z) == 0, "hit " + x + ", " + z + " from " + car.at);
                }
            }
        }
        return pilot;
    }

    @Test
    void itDrivesRoundWallsInItsLane() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int x = 150; x < 170; x++) yard.put(x, 64, 3, 1.5);
        for (int z = 100; z < 110; z++) yard.put(397, 64, z, 1.5);
        assertEquals(Stop.ARRIVED, driveAmong(yard, Integer.MAX_VALUE).stop());
    }

    @Test
    void itStopsBeforeAWallRightAcrossAndGoesOnWhenItOpens() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -20; z < 20; z++) yard.put(200, 64, z, 1.5);
        assertEquals(Stop.BLOCKED, driveAmong(yard, Integer.MAX_VALUE).stop());
        assertEquals(Stop.ARRIVED, driveAmong(yard, 400).stop());
    }

    @Test
    void aSecondWallDoesNotMakeItForgetTheFirst() {
        // Wherever the first stands between two looks.
        for (int first = 190; first < 206; first++) {
            LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
            for (int z = -20; z < 20; z++) yard.put(first, 64, z, 1.5).put(first + 25, 64, z, 1.5);
            assertEquals(Stop.BLOCKED, driveAmong(yard, Integer.MAX_VALUE).stop());
        }
    }

    @Test
    void itGivesUpAgainstAWall() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN);
        pilot.follow(route, 0);
        for (int i = 0; i < 200; i++) tick(pilot, car, FREE);
        car.wall = true;
        int ticks = 0;
        while (!pilot.done()) {
            tick(pilot, car, FREE);
            assertTrue(++ticks < 100);
        }
        assertEquals(Stop.STUCK, pilot.stop());
        assertEquals(60, ticks, 3);
    }

    @Test
    void toldToFinishItBrakesInItsLane() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN);
        pilot.follow(route, 0);
        for (int i = 0; i < 200; i++) tick(pilot, car, FREE);
        pilot.finish(Stop.LOST);
        assertFalse(pilot.done());
        while (!pilot.done()) assertTrue(tick(pilot, car, FREE).throttle() <= 0);
        assertEquals(0, car.speed);
        assertEquals(2.5, car.at.z(), 0.3);
        assertEquals(Stop.LOST, pilot.stop());
    }

    @Test
    void aNewRouteTheSameWayIsFollowedAndOneBehindIsNot() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN);
        pilot.follow(route, 0);
        for (int i = 0; i < 200; i++) tick(pilot, car, FREE);
        pilot.reroute(corner(), car.at.x(), car.facing());
        assertNull(pilot.stop());

        RoadNetwork city = new Roads().node(0, 0, 0).node(1, 400, 0).road(0, 1).build();
        DirectedRoad west = city.directions(city.roads().getFirst()).get(1);
        pilot.reroute(route(city, west, 400 - car.at.x(), west.road(), 0), 0, car.facing());
        assertEquals(Stop.LOST, pilot.stop());
    }

    @Test
    void itStartsOnlyOnTheRoadAndFacingTheRightWay() {
        RoadRoute route = corner();
        Point lane = route.lanePoint(50);
        assertNull(DriveAutopilot.refusal(route, 50, lane, new Point(1, 0, 1)));
        assertEquals(Refusal.WRONG_WAY, DriveAutopilot.refusal(route, 50, lane, new Point(-1, 0, 0)));
        assertEquals(Refusal.WRONG_WAY, DriveAutopilot.refusal(route, 50, lane, new Point(0.4, 0, 1)));
        assertEquals(Refusal.OFF_ROAD, DriveAutopilot.refusal(route, 50, new Point(50, 64, 9), new Point(1, 0, 0)));
        assertEquals(Refusal.NO_ROUTE, DriveAutopilot.refusal(null, 0, lane, new Point(1, 0, 0)));
    }
}
