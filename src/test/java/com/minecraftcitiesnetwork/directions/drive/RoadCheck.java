package com.minecraftcitiesnetwork.directions.drive;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Drives every lane of a road network and every turn from one road into the next, over a world save, with the
 * autopilot, and says where a vehicle does not get through, touches something, or has to search for a way. Run it with
 * {@code ./gradlew checkRoads}.
 */
final class RoadCheck {
    private static final Logger LOGGER = Logger.getLogger(RoadCheck.class.getName());
    /** Driven before a junction and after it. */
    static final double BEYOND = 48;
    /** Ticks before a search's way is there, about as on a server. */
    private static final int SEARCH_TICKS = 6;
    /** How far on from where a piece begins it may start, where a vehicle does not fit at its beginning. */
    private static final double START_WITHIN = 10;
    /** Further apart than this, two places where something goes wrong are two places. */
    private static final double PLACE = 16;
    /** Kept free beside the vehicle where the world is not looked at: none, as the autopilot is given it. */
    private static final double FREE = Double.POSITIVE_INFINITY;
    /** Steps a move is tried in, and the least share of a blocked move that sliding along the wall must keep. */
    private static final double MOVE_STEP = 0.5;
    private static final double SLIDE = 0.15;
    private static final int SHOWN = 40;
    /** Nearer the end than this, it brakes to stop there, which is no slowness. */
    private static final double ENDING = 24;

    enum Kind { LANE, TURN }

    /** From worst to best. */
    enum Verdict { STARTS_IN_A_WALL, FAILS, TOUCHES, CRAWLS, PASSES }

    /**
     * A vehicle of one size and speed. Speeds are in blocks a tick.
     *
     * @param maxSpeed     the vehicle's own, which the autopilot drives at {@code share} of
     * @param acceleration what it gains each tick
     */
    enum Size {
        // The car of the drives recorded on 2026-12-20, and a lorry.
        CAR(2.45, 2.42, 1.16, 1.45, 0.012),
        LONG(4, 4, 1.25, 1.0, 0.006);

        private static final double SHARE = 0.7;
        private static final double BRAKING = 3.5;
        private static final double TURN_RATE = 8;
        final double ahead;
        final double behind;
        final double halfWidth;
        final double maxSpeed;
        final double acceleration;

        Size(double ahead, double behind, double halfWidth, double maxSpeed, double acceleration) {
            this.ahead = ahead;
            this.behind = behind;
            this.halfWidth = halfWidth;
            this.maxSpeed = maxSpeed;
            this.acceleration = acceleration;
        }

        @NotNull AutopilotVehicle vehicle() {
            return new AutopilotVehicle(maxSpeed * SHARE, TURN_RATE, acceleration * BRAKING, ahead, behind, halfWidth);
        }
    }

    /** A lane, or a turn from one road into the next, as a route. */
    record Piece(@NotNull String name, @NotNull Kind kind, @NotNull RoadRoute route) {
    }

    /**
     * How driving a piece went.
     *
     * @param where   the first touch, or where it stopped, or where it was slowest
     * @param slowest in blocks a second, after it had its speed
     * @param way     seconds along a way that was searched for
     */
    record Result(@NotNull String piece, @NotNull Size size, @NotNull Verdict verdict, @NotNull Point where,
            double slowest, double way, double seconds) {
    }

    /** Pieces that go wrong near one another. */
    record Place(@NotNull Point at, @NotNull Verdict worst, @NotNull List<String> pieces) {
    }

    /** Runs what is given it that many ticks later, on the thread that ticks it, as the searches would come back. */
    private static final class Later implements Executor {
        private final Queue<Runnable[]> due = new ArrayDeque<>();
        private final Queue<Integer> when = new ArrayDeque<>();
        private int tick;

        @Override
        public void execute(@NotNull Runnable task) {
            due.add(new Runnable[] {task});
            when.add(tick + SEARCH_TICKS);
        }

        void tick() {
            tick++;
            while (!when.isEmpty() && when.peek() <= tick) {
                when.poll();
                due.poll()[0].run();
            }
        }
    }

    private RoadCheck() {
    }

    private static @NotNull String name(@NotNull DirectedRoad road) {
        return road.road().id() + (road.forward() ? "+" : "-");
    }

    /** Every lane, and every turn a route may take: on from each road along each other, or back at a dead end. */
    static @NotNull List<Piece> pieces(@NotNull RoadNetwork network) {
        List<Piece> pieces = new ArrayList<>();
        for (DirectedRoad road : network.directed()) {
            if (!road.road().closed() && road.length() > 1) {
                pieces.add(new Piece(name(road), Kind.LANE, new RoadRoute(network, List.of(road), 0, road.length(), 0)));
            }
        }
        for (DirectedRoad in : network.directed()) {
            if (in.road().closed()) {
                continue;
            }
            List<DirectedRoad> ways = network.leaving(in.end()).stream().filter(way -> !way.road().closed()).toList();
            for (DirectedRoad out : ways) {
                if (out == network.reverse(in) && ways.size() > 1) {
                    continue;
                }
                List<DirectedRoad> roads = new ArrayList<>(List.of(in, out));
                double from = in.length() - BEYOND;
                DirectedRoad before = from < 0 ? straightestInto(network, in) : null;
                if (before != null) {
                    roads.addFirst(before);
                    from += before.length();
                }
                RoadRoute route = new RoadRoute(network, roads, Math.max(0, from), Math.min(out.length(), BEYOND), 0);
                pieces.add(new Piece(name(in) + " " + name(out), Kind.TURN, route));
            }
        }
        return pieces;
    }

    /** The road a vehicle most likely comes onto this one from: the one that turns least, but not this one back. */
    private static @Nullable DirectedRoad straightestInto(@NotNull RoadNetwork network, @NotNull DirectedRoad road) {
        DirectedRoad best = null;
        double least = Double.POSITIVE_INFINITY;
        Point onto = road.line().heading(0, Math.min(road.length(), 8));
        for (DirectedRoad other : network.directed()) {
            if (other.end() != road.start() || other.road().closed() || other == network.reverse(road)) {
                continue;
            }
            double turn = Math.abs(Angles.between(other.line().heading(Math.max(0, other.length() - 8), other.length()), onto));
            if (turn < least) {
                least = turn;
                best = other;
            }
        }
        return best;
    }

    /** Drives a piece, with the blocks stopping the vehicle as they would in the game. */
    static @NotNull Result drive(@NotNull Piece piece, @NotNull RoadBlocks blocks, @NotNull Size size) {
        AutopilotVehicle vehicle = size.vehicle();
        RoadRoute route = piece.route();
        VehicleBody body = new VehicleBody(blocks, vehicle, 0);
        Point start = route.lanePoint(0, vehicle.halfWidth());
        double hx = 1;
        double hz = 0;
        double floor = Double.NaN;
        double along = 0;
        for (; along <= Math.min(START_WITHIN, route.length() / 2) && Double.isNaN(floor); along++) {
            start = route.lanePoint(along, vehicle.halfWidth());
            Point heading = route.line().heading(along, along + 4);
            double length = Math.max(1e-9, Math.hypot(heading.x(), heading.z()));
            hx = heading.x() / length;
            hz = heading.z() / length;
            for (double from : new double[] {start.y() + 1, start.y() + 2, start.y()}) {
                floor = body.stand(start.x(), start.z(), hx, hz, from);
                if (!Double.isNaN(floor)) {
                    break;
                }
            }
        }
        if (Double.isNaN(floor)) {
            return new Result(piece.name(), size, Verdict.STARTS_IN_A_WALL, route.lanePoint(0, vehicle.halfWidth()), 0, 0, 0);
        }
        SimulatedVehicle car = new SimulatedVehicle(size.maxSpeed, size.acceleration, vehicle.ahead());
        car.resume(new Point(start.x(), floor, start.z()), Math.toDegrees(Math.atan2(-hx, hz)), vehicle.speed(), 0);
        Later later = new Later();
        DriveAutopilot pilot = new DriveAutopilot(vehicle, blocks, later);
        pilot.follow(route, along - 1);
        int limit = (int) (route.length() / vehicle.speed() * 4) + 1200;
        Point end = route.line().at(route.length());
        Point touched = null;
        Point slowestAt = car.at;
        double slowest = Double.POSITIVE_INFINITY;
        boolean hadSpeed = false;
        int way = 0;
        int n = 0;
        for (; n < limit && !pilot.done(); n++) {
            AutopilotControls controls = pilot.tick(car.at, car.facing(), car.speed, FREE, FREE);
            later.tick();
            if (pilot.doing() == DriveAutopilot.Doing.WAY) {
                way++;
            }
            Point was = car.at;
            double yaw = car.yaw;
            car.tick(controls);
            double[] stands = {floor};
            Point to = move(body, was, yaw, car, stands);
            if (to == null) {
                touched = touched == null ? was : touched;
                car.at = was;
                car.speed = 0;
            } else {
                floor = stands[0];
                car.at = new Point(to.x(), floor, to.z());
            }
            hadSpeed |= car.speed >= vehicle.speed() * 0.9;
            boolean ending = car.at.distanceTo(end.x(), end.z()) < ENDING;
            double forward = Math.max(0, car.speed);
            if (hadSpeed && !ending && pilot.stop() == null && forward < slowest) {
                slowest = forward;
                slowestAt = car.at;
            }
        }
        double seconds = n / 20.0;
        double slow = slowest == Double.POSITIVE_INFINITY ? vehicle.speed() * 20 : slowest * 20;
        if (pilot.stop() != DriveAutopilot.Stop.ARRIVED) {
            return new Result(piece.name(), size, Verdict.FAILS, car.at, slow, way / 20.0, seconds);
        }
        if (touched != null) {
            return new Result(piece.name(), size, Verdict.TOUCHES, touched, slow, way / 20.0, seconds);
        }
        Verdict verdict = way > 0 ? Verdict.CRAWLS : Verdict.PASSES;
        return new Result(piece.name(), size, verdict, slowestAt, slow, way / 20.0, seconds);
    }

    /**
     * Where the vehicle gets to this tick from where it was, turned first and then moved, or null when a block holds
     * it. Turning into something leaves it facing as it was; moving into something slides it along.
     *
     * @param floor how high it stands, and then how high it stands where it gets to
     */
    private static @Nullable Point move(@NotNull VehicleBody body, @NotNull Point was, double yaw,
            @NotNull SimulatedVehicle car, double @NotNull [] floor) {
        if (car.yaw != yaw && Double.isNaN(stand(body, was, car.yaw, floor[0]))) {
            car.yaw = yaw;
        }
        double mx = car.at.x() - was.x();
        double mz = car.at.z() - was.z();
        double[] f = {floor[0]};
        Point to = tryMove(body, was, mx, mz, car.yaw, f);
        if (to == null) {
            double full = Math.hypot(mx, mz);
            double[] fx = {floor[0]};
            double[] fz = {floor[0]};
            Point x = tryMove(body, was, mx, 0, car.yaw, fx);
            Point z = tryMove(body, was, 0, mz, car.yaw, fz);
            double kx = x == null ? 0 : Math.abs(mx) / full;
            double kz = z == null ? 0 : Math.abs(mz) / full;
            if (Math.max(kx, kz) <= SLIDE) {
                return null;
            }
            to = kx >= kz ? x : z;
            f = kx >= kz ? fx : fz;
        }
        floor[0] = f[0];
        return to;
    }

    private static @Nullable Point tryMove(@NotNull VehicleBody body, @NotNull Point from, double mx, double mz,
            double yaw, double @NotNull [] floor) {
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(mx, mz) / MOVE_STEP));
        double f = floor[0];
        Point at = from;
        for (int k = 1; k <= steps; k++) {
            at = new Point(from.x() + mx * k / steps, f, from.z() + mz * k / steps);
            f = stand(body, at, yaw, f);
            if (Double.isNaN(f)) {
                return null;
            }
        }
        floor[0] = f;
        return at;
    }

    private static double stand(@NotNull VehicleBody body, @NotNull Point at, double yaw, double floor) {
        double r = Math.toRadians(yaw);
        return body.stand(at.x(), at.z(), -Math.sin(r), Math.cos(r), floor);
    }

    /** What went wrong, gathered into places, the most first. */
    static @NotNull List<Place> places(@NotNull List<Result> results) {
        List<Result> wrong = results.stream().filter(r -> r.verdict() != Verdict.PASSES)
                .sorted(Comparator.comparing(Result::verdict)).toList();
        List<List<Result>> groups = new ArrayList<>();
        for (Result result : wrong) {
            List<Result> near = groups.stream().filter(g -> g.getFirst().where()
                    .distanceTo(result.where().x(), result.where().z()) <= PLACE).findFirst().orElse(null);
            if (near == null) {
                near = new ArrayList<>();
                groups.add(near);
            }
            near.add(result);
        }
        return groups.stream().map(g -> new Place(g.getFirst().where(), g.getFirst().verdict(),
                        g.stream().map(Result::piece).toList()))
                .sorted(Comparator.comparing(Place::worst).thenComparing(p -> -p.pieces().size())).toList();
    }

    /**
     * The road file, the world's region folder, the report to write, the sizes, and optionally an area
     * {@code x,z,radius} to check alone.
     */
    public static void main(String[] args) throws IOException, RoadNetworkReader.RoadFileException {
        RoadNetwork network;
        try (Reader in = Files.newBufferedReader(Path.of(args[0]))) {
            network = RoadNetworkReader.read(in);
        }
        double[] area = args.length > 4 && !args[4].isBlank()
                ? Arrays.stream(args[4].split(",")).mapToDouble(Double::parseDouble).toArray() : null;
        List<Piece> pieces = pieces(network).stream().filter(p -> area == null || isIn(p, area)).toList();
        double low = network.roads().stream().flatMap(r -> r.line().points().stream()).mapToDouble(Point::y).min().orElse(0);
        double high = network.roads().stream().flatMap(r -> r.line().points().stream()).mapToDouble(Point::y).max().orElse(0);
        WorldSave save = new WorldSave(Path.of(args[1]), (int) low - 8, (int) high + 8);
        List<Size> sizes = Arrays.stream(args[3].split(",")).map(s -> Size.valueOf(s.trim().toUpperCase(Locale.ROOT))).toList();
        LOGGER.info(pieces.size() + " lanes and turns, for " + sizes);
        List<Result> results = new ArrayList<>();
        for (Size size : sizes) {
            AtomicInteger done = new AtomicInteger();
            long started = System.nanoTime();
            List<Result> each = ForkJoinPool.commonPool().submit(() -> pieces.parallelStream().map(p -> {
                Result r = drive(p, save, size);
                if (done.incrementAndGet() % 2000 == 0) {
                    LOGGER.info(size + ": " + done.get() + " of " + pieces.size());
                }
                return r;
            }).toList()).join();
            results.addAll(each);
            LOGGER.info(summary(size, each, (System.nanoTime() - started) / 1e9));
        }
        write(Path.of(args[2]), results);
        List<String> problems = save.problems();
        if (!problems.isEmpty()) {
            // Taken as clear, as an unloaded chunk is: what is said of the roads through them is worth nothing.
            LOGGER.warning(problems.size() + " chunks could not be read and were taken as clear, as: "
                    + String.join("; ", problems.stream().limit(5).toList()));
        }
        StringBuilder text = new StringBuilder("Places where something goes wrong, the worst first:");
        for (Size size : sizes) {
            List<Place> places = places(results.stream().filter(r -> r.size() == size).toList());
            text.append(String.format(Locale.ROOT, "%n%s: %d places", size, places.size()));
            for (Place place : places.stream().limit(SHOWN).toList()) {
                text.append(String.format(Locale.ROOT, "%n  %-16s %.0f, %.0f, %.0f: %s", place.worst(), place.at().x(),
                        place.at().y(), place.at().z(), String.join("; ", place.pieces().stream().limit(6).toList())));
            }
        }
        LOGGER.info(text + "\nEvery piece is in " + args[2]);
    }

    private static boolean isIn(@NotNull Piece piece, double @NotNull [] area) {
        return piece.route().line().points().stream().anyMatch(p -> Math.hypot(p.x() - area[0], p.z() - area[1]) <= area[2]);
    }

    private static @NotNull String summary(@NotNull Size size, @NotNull List<Result> results, double seconds) {
        String counts = Arrays.stream(Verdict.values()).map(v -> v + " " + results.stream().filter(r -> r.verdict() == v).count())
                .collect(Collectors.joining(", "));
        return String.format(Locale.ROOT, "%s, in %.0f s: %s", size, seconds, counts);
    }

    private static void write(@NotNull Path file, @NotNull List<Result> results) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("size,piece,verdict,x,y,z,slowest_blocks_a_second,searched_way_seconds,seconds");
        results.stream().sorted(Comparator.comparing(Result::size).thenComparing(Result::verdict).thenComparing(Result::piece))
                .forEach(r -> lines.add(String.format(Locale.ROOT, "%s,%s,%s,%.1f,%.1f,%.1f,%.1f,%.2f,%.2f", r.size(), r.piece(),
                        r.verdict(), r.where().x(), r.where().y(), r.where().z(), r.slowest(), r.way(), r.seconds())));
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.write(file, lines);
    }
}
