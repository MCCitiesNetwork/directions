package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Refusal;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Stop;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
        AutopilotControls controls = pilot.tick(car.at, car.facing(), car.speed, clear, FREE);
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
            DriveAutopilot pilot = new DriveAutopilot(car.figures(share), RoadBlocks.UNKNOWN, Runnable::run);
            pilot.follow(route, 0);
            double along = 0;
            int limit = (int) (route.length() / maxSpeed / share * 6) + 2000;
            int n = 0;
            for (; n < limit && !pilot.done(); n++) {
                tick(pilot, car, FREE);
                Assertions.assertTrue(car.speed >= 0, "reversed");
                Assertions.assertTrue(car.speed <= maxSpeed * share + acceleration, "too fast: " + car.speed);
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
            Assertions.assertTrue(pilot.done(), "never finished a route of " + route.length() + ", at " + along);
            Assertions.assertEquals(Stop.ARRIVED, pilot.stop());
            Assertions.assertEquals(0, car.speed);
            Assertions.assertTrue(car.at.distanceTo(route.lanePoint(route.length()).x(), route.lanePoint(route.length()).z()) <= 4,
                    "stopped " + car.at + " short of " + route.lanePoint(route.length()));
        }
        // At a few hairpins, and where the map has a short link narrower than the roads it joins.
        Assertions.assertTrue(worst <= 3.1, "left the road by " + worst + ": " + where);
        // Hairpins from one road into another are in this too: about a quarter of it.
        Assertions.assertTrue(wide / ticks < 0.006, "over the edge for " + wide / ticks);
    }

    /** East along a dead end 200 long, and back to 20 from its start. */
    private static RoadRoute deadEnd() {
        RoadNetwork street = new Roads().node(0, 0, 0).node(1, 200, 0).road(0, 1).build();
        return new RoadRoute(street, street.directions(street.roads().getFirst()), 50, 180, 0);
    }

    @ParameterizedTest
    @CsvSource({"0.3, 0.004", "1.4, 0.006", "1.8, 0.02"})
    void itTurnsRoundAtADeadEnd(double maxSpeed, double acceleration) {
        RoadRoute route = deadEnd();
        SimulatedVehicle car = new SimulatedVehicle(maxSpeed, acceleration, 2.3);
        car.put(route.lanePoint(0), headingAt(route));
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        double furthest = 0;
        for (int i = 0; i < 6000 && !pilot.done(); i++) {
            tick(pilot, car, FREE);
            Assertions.assertTrue(car.speed >= 0, "reversed");
            furthest = Math.max(furthest, car.at.x() + car.ahead);
            Assertions.assertTrue(Math.abs(car.at.z()) < 5, "left the road at " + car.at);
            // In the right-hand lane for the way back soon after the turn.
            if (car.facing().x() < -0.9 && car.at.x() < 170) Assertions.assertEquals(-1.88, car.at.z(), 0.5);
        }
        Assertions.assertEquals(Stop.ARRIVED, pilot.stop());
        Assertions.assertEquals(20, car.at.x(), 4);
        Assertions.assertTrue(furthest <= 200, "past the end of the road, to " + furthest);
    }

    @Test
    void itTurnsRoundBeforeAWallNearADeadEnd() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -20; z < 20; z++) yard.put(185, 64, z, 1.5);
        RoadRoute route = deadEnd();
        SimulatedVehicle car = car(route);
        car.at = new Point(car.at.x(), 64, car.at.z());
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), yard, Runnable::run);
        pilot.follow(route, 0);
        for (int i = 0; i < 6000 && !pilot.done(); i++) {
            tick(pilot, car, FREE);
            Assertions.assertTrue(car.at.x() + car.ahead < 185, "hit the wall");
        }
        Assertions.assertEquals(Stop.ARRIVED, pilot.stop());
    }

    @Test
    void facingTheWrongWayItTurnsRoundToStart() {
        RoadRoute route = corner();
        for (double[] facing : new double[][] {{-1, 0}, {0, 1}, {0, -1}}) {
            SimulatedVehicle car = car(route);
            car.put(route.lanePoint(50), new Point(facing[0], 0, facing[1]));
            DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
            pilot.follow(route, 50);
            for (int i = 0; i < 6000 && !pilot.done(); i++) {
                tick(pilot, car, FREE);
                Assertions.assertTrue(car.at.x() > 40 && Math.abs(car.at.z() - 2.5) < 8 || car.at.x() > 390, "went off to " + car.at);
            }
            Assertions.assertEquals(Stop.ARRIVED, pilot.stop());
        }
    }

    @Test
    void standingPastTheEndItHasArrivedWhicheverWayItFaces() {
        for (double[] way : new double[][] {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            RoadNetwork street = new Roads().node(0, 0, 0).node(1, 100 * way[0], 100 * way[1]).road(0, 1).build();
            DirectedRoad road = street.directed().getFirst();
            RoadRoute route = new RoadRoute(street, List.of(road), 0, road.length(), 0);
            SimulatedVehicle car = car(route);
            car.put(new Point(101 * way[0], 64, 101 * way[1]), new Point(way[0], 0, way[1]));
            DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
            pilot.follow(route, route.length() - 1);
            for (int i = 0; i < 10; i++) tick(pilot, car, FREE);
            Assertions.assertEquals(Stop.ARRIVED, pilot.stop());
        }
    }

    @Test
    void itSaysSoWhereThereIsNoRoomToTurnRound() {
        RoadRoute route = deadEnd();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        for (int i = 0; i < 6000 && !pilot.done(); i++) {
            tick(pilot, car, FREE);
            car.boxedIn = car.speed == 0 && car.at.x() > 150;
        }
        Assertions.assertEquals(Stop.TURN_ROUND, pilot.stop());
    }

    @Test
    void itTakesAnOrdinaryCornerAtAUsefulSpeed() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        double slowest = 9;
        while (car.at.z() < 40) {
            tick(pilot, car, FREE);
            if (car.at.x() > 380) slowest = Math.min(slowest, car.speed);
        }
        Assertions.assertTrue(slowest * 20 > 7, "took a right angle at " + slowest * 20 + " blocks a second");
    }

    @Test
    void onAStraightItKeepsToTheRight() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        while (car.at.x() < 370) {
            tick(pilot, car, FREE);
            // Clear of the edge, which is 5 from the middle, and of the other lane. It starts in the middle of its own.
            if (car.at.x() > 30) Assertions.assertEquals(1.88, car.at.z(), 0.1);
        }
    }

    @Test
    void itWaitsBehindSomethingAndGoesOnWhenItLeaves() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        for (int i = 0; i < 1000 && (i < 10 || car.speed > 0); i++) tick(pilot, car, 200 - car.at.x() - car.ahead);
        Assertions.assertEquals(200 - DriveAutopilot.GAP, car.at.x() + car.ahead, 1.5);
        for (int i = 0; i < 100; i++) tick(pilot, car, 200 - car.at.x() - car.ahead);
        Assertions.assertNull(pilot.stop());
        for (int i = 0; i < 100; i++) tick(pilot, car, FREE);
        Assertions.assertTrue(car.speed > 0);
        Assertions.assertNull(pilot.stop());
    }

    @Test
    void itGivesUpBehindSomethingThatStays() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        int waited = 0;
        while (!pilot.done()) {
            tick(pilot, car, 100 - car.at.x() - car.ahead);
            if (car.speed == 0 && car.at.x() > 50) waited++;
            Assertions.assertTrue(waited < 300);
        }
        Assertions.assertEquals(Stop.BLOCKED, pilot.stop());
        Assertions.assertEquals(200, waited, 3);
    }

    /** Drives the corner road with these blocks on it, and fails if any comes inside the vehicle. */
    private static DriveAutopilot driveAmong(RoadBlocks blocks, int gone) {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        car.at = new Point(car.at.x(), 64, car.at.z());
        boolean[] cleared = new boolean[1];
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7),
                (x, y, z) -> cleared[0] && y >= 64 ? 0 : blocks.height(x, y, z), Runnable::run);
        pilot.follow(route, 0);
        for (int i = 0; i < 4000 && !pilot.done(); i++) {
            cleared[0] = i >= gone;
            tick(pilot, car, FREE);
            Point facing = car.facing();
            for (double a = -car.ahead; a <= car.ahead; a += 0.23) {
                for (double side = -1.12; side <= 1.12; side += 0.28) {
                    int x = (int) Math.floor(car.at.x() + facing.x() * a - facing.z() * side);
                    int z = (int) Math.floor(car.at.z() + facing.z() * a + facing.x() * side);
                    Assertions.assertTrue(cleared[0] || blocks.height(x, 64, z) == 0, "hit " + x + ", " + z + " from " + car.at);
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
        Assertions.assertEquals(Stop.ARRIVED, driveAmong(yard, Integer.MAX_VALUE).stop());
    }

    @Test
    void itStopsBeforeAWallRightAcrossAndGoesOnWhenItOpens() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -20; z < 20; z++) yard.put(200, 64, z, 1.5);
        Assertions.assertEquals(Stop.BLOCKED, driveAmong(yard, Integer.MAX_VALUE).stop());
        Assertions.assertEquals(Stop.ARRIVED, driveAmong(yard, 400).stop());
    }

    @Test
    void aSecondWallDoesNotMakeItForgetTheFirst() {
        // Wherever the first stands between two looks.
        for (int first = 190; first < 206; first++) {
            LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
            for (int z = -20; z < 20; z++) yard.put(first, 64, z, 1.5).put(first + 25, 64, z, 1.5);
            Assertions.assertEquals(Stop.BLOCKED, driveAmong(yard, Integer.MAX_VALUE).stop());
        }
    }

    @Test
    void itGivesUpAgainstAWall() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        for (int i = 0; i < 200; i++) tick(pilot, car, FREE);
        car.wall = true;
        int ticks = 0;
        while (!pilot.done()) {
            tick(pilot, car, FREE);
            Assertions.assertTrue(++ticks < 100);
        }
        Assertions.assertEquals(Stop.STUCK, pilot.stop());
        Assertions.assertEquals(60, ticks, 3);
    }

    /** Whether any of these blocks is inside the vehicle. */
    private static boolean touches(RoadBlocks blocks, SimulatedVehicle car) {
        Point facing = car.facing();
        for (double a = -car.ahead; a <= car.ahead; a += 0.23) {
            for (double side = -1.12; side <= 1.12; side += 0.28) {
                int x = (int) Math.floor(car.at.x() + facing.x() * a - facing.z() * side);
                int z = (int) Math.floor(car.at.z() + facing.z() * a + facing.x() * side);
                if (blocks.height(x, 64, z) > 0) return true;
            }
        }
        return false;
    }

    /** Drives the corner road from there, where blocks stop the vehicle as they do in the game. */
    private static Drive driveInto(RoadBlocks blocks, double from) {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        car.put(new Point(from, 64, 2.5), headingAt(route));
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), blocks, Runnable::run);
        pilot.follow(route, from);
        Drive drive = new Drive();
        for (int i = 0; i < 6000 && !pilot.done(); i++) {
            Point at = car.at;
            double yaw = car.yaw;
            tick(pilot, car, FREE);
            drive.backed |= car.speed < 0;
            if (touches(blocks, car)) {
                drive.hits++;
                car.at = at;
                car.yaw = yaw;
                car.speed = 0;
            }
        }
        drive.stop = pilot.stop();
        return drive;
    }

    private static final class Drive {
        private Stop stop;
        private boolean backed;
        private int hits;
    }

    @Test
    void itFindsAWayBetweenWallsThatMovingOverIsTooSlowFor() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = 0; z < 20; z++) yard.put(150, 64, z, 1.5);
        for (int z = -20; z < 0; z++) yard.put(161, 64, z, 1.5);
        Drive drive = driveInto(yard, 20);
        Assertions.assertEquals(Stop.ARRIVED, drive.stop);
        Assertions.assertEquals(0, drive.hits);
    }

    @Test
    void withItsNoseAtAWallItBacksUpAndGoesRound() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = 0; z < 8; z++) yard.put(103, 64, z, 1.5);
        Drive drive = driveInto(yard, 100.2);
        Assertions.assertEquals(Stop.ARRIVED, drive.stop);
        Assertions.assertTrue(drive.backed);
    }

    /** As one was, halfway up from a slab to a block: the Vehicles plugin saw nothing, and the server held it. */
    @Test
    void heldInPlaceAtFullSpeedItSoonBacksUp() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        while (car.at.x() < 250) tick(pilot, car, FREE);
        Point held = car.at;
        int ticks = 0;
        for (; car.speed >= 0; ticks++) {
            Assertions.assertTrue(ticks < 250, "still held at a speed of " + car.speed);
            tick(pilot, car, FREE);
            car.at = held;
        }
        // It comes loose as it goes backwards.
        while (!pilot.done()) tick(pilot, car, FREE);
        Assertions.assertEquals(Stop.ARRIVED, pilot.stop());
    }

    @Test
    void itDoesNotBackIntoWhatIsBehindIt() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -20; z < 20; z++) yard.put(103, 64, z, 1.5).put(96, 64, z, 1.5);
        Drive drive = driveInto(yard, 100.2);
        Assertions.assertEquals(Stop.BLOCKED, drive.stop);
        Assertions.assertEquals(0, drive.hits);
    }

    @Test
    void toldToFinishItBrakesInItsLane() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        for (int i = 0; i < 200; i++) tick(pilot, car, FREE);
        pilot.finish(Stop.LOST);
        Assertions.assertFalse(pilot.done());
        while (!pilot.done()) Assertions.assertTrue(tick(pilot, car, FREE).throttle() <= 0);
        Assertions.assertEquals(0, car.speed);
        Assertions.assertEquals(1.88, car.at.z(), 0.3);
        Assertions.assertEquals(Stop.LOST, pilot.stop());
    }

    @Test
    void aNewRouteTheSameWayIsFollowedAndForOneBehindItTurnsRound() {
        RoadRoute route = corner();
        SimulatedVehicle car = car(route);
        DriveAutopilot pilot = new DriveAutopilot(car.figures(0.7), RoadBlocks.UNKNOWN, Runnable::run);
        pilot.follow(route, 0);
        for (int i = 0; i < 200; i++) tick(pilot, car, FREE);
        pilot.reroute(corner(), car.at.x(), car.facing());
        Assertions.assertTrue(tick(pilot, car, FREE).throttle() >= 0);
        Assertions.assertNull(pilot.stop());

        RoadNetwork city = new Roads().node(0, 0, 0).node(1, 400, 0).road(0, 1).build();
        DirectedRoad west = city.directions(city.roads().getFirst()).get(1);
        pilot.reroute(route(city, west, 400 - car.at.x(), west.road(), 0), 0, car.facing());
        while (car.speed > 0) {
            Assertions.assertTrue(tick(pilot, car, FREE).throttle() <= 0);
            Assertions.assertEquals(1.88, car.at.z(), 0.3);
        }
        for (int i = 0; i < 6000 && !pilot.done(); i++) tick(pilot, car, FREE);
        Assertions.assertEquals(Stop.ARRIVED, pilot.stop());
        Assertions.assertEquals(0, car.at.x(), 4);
    }

    @Test
    void itStartsOnlyOnTheRoad() {
        RoadRoute route = corner();
        Point lane = route.lanePoint(50);
        Assertions.assertNull(DriveAutopilot.refusal(route, 50, lane));
        Assertions.assertEquals(Refusal.OFF_ROAD, DriveAutopilot.refusal(route, 50, new Point(50, 64, 9)));
        Assertions.assertEquals(Refusal.NO_ROUTE, DriveAutopilot.refusal(null, 0, lane));
    }
}
