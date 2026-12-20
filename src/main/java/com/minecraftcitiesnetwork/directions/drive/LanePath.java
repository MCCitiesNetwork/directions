package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The line an autopilot drives along a route, with its corners rounded and moved round what stands in the way, and how
 * fast each part may be driven. Only the part near the vehicle is laid out, and it moves along with it. The whole
 * vehicle is then tried all along it, and where it does not fit, {@link WaySearch} looks for a way past.
 */
final class LanePath {
    private static final double STEP = 1;
    /** Points either side that each point is averaged with. */
    private static final int ROUNDING = 7;
    /** Either side of a point, to measure the bend there. */
    private static final int BEND = 6;
    /** The share of full lock a bend may need, which leaves some to correct with. */
    private static final double LOCK = 0.8;
    /** The share of the brakes planned on. */
    static final double BRAKES = 0.8;

    /** Points behind the vehicle that stay in the line, to measure bends and distances from. */
    private static final int BEHIND = 10;
    /** Points driven before looking again, and points ahead that stay as they were. */
    private static final int LOOK_EVERY = 16;
    private static final int SETTLED = 8;
    /** Looked over beyond the braking distance. */
    private static final int BEYOND = 48;
    /** Points either side that a move aside is averaged with. */
    private static final int EASING = 5;
    /** The fastest past something close beside the vehicle, and the points before and after that it counts for. */
    private static final double TIGHT_SPEED = 0.5;
    private static final int TIGHT_ROUND = 4;
    private static final double LOST_FLOOR = 1.5;
    /** Ahead of the nose when it stops to turn round. */
    private static final double SWING = 3;

    /** More than the vehicle that must be free along the line, since it does not keep to it exactly. */
    private static final double MARGIN = 0.1;
    /** Points either side that show which way the vehicle faces on the line. */
    private static final int FACING = 2;
    /** Points after the vehicle turned onto the line that it is not yet straight on. */
    private static final int STRAIGHTENING = 6;
    /** Ticks driven while a way is searched for, and points before the place it is for. */
    private static final int SEARCH_TICKS = 10;
    private static final int RUN_UP = 24;
    private static final int LEAST_RUN_UP = 6;
    /** Points in a row that the vehicle fits at before it is past, and the most points looked over for them. */
    private static final int PAST = 8;
    private static final int LONGEST = 40;
    /** The fastest along a way that was searched for, with room to spare all along it and without. */
    private static final double ROOMY_WAY_SPEED = 0.7;
    private static final double WAY_SPEED = 0.35;

    /** A way being searched for, from that point of the lane, or from where the vehicle stands, to another. */
    private record Search(boolean standing, int from, int to, @NotNull CompletableFuture<WaySearch.@Nullable Way> way) {
    }

    private final AutopilotVehicle vehicle;
    private final LaneFitter fitter;
    private final SeenBlocks blocks;
    private final VehicleBody body;
    private final VehicleBody tail;
    private final Executor searches;
    /** Where on the route it ends to turn round, or null when it goes to the route's end. */
    private final @Nullable Double turnBack;
    /** The whole lane as the road map has it. */
    private List<Point> lane;
    private Point[] rights;
    private double[] offsets;
    private double[] floors;
    private boolean[] tight;
    /** The part looked over: the line, from point {@link #first} of the lane to before {@link #end}. */
    private Line line;
    private double[] speeds;
    private double step;
    private int first;
    private int end;
    private int looked = -1;
    /** The first point the vehicle does not fit at, or -1. */
    private int wall = -1;
    /** The points from {@link #found} to before this are a way that was searched for, and stay as they are. */
    private int settled;
    private int found;
    private double waySpeed = WAY_SPEED;
    private @Nullable Search search;
    /** The wall no way was found past. */
    private int noWay = -1;

    /** @param searches where to search for ways past what stands on the road */
    LanePath(@NotNull RoadRoute route, double from, @NotNull AutopilotVehicle vehicle, @NotNull RoadBlocks blocks,
            @NotNull Executor searches) {
        this.vehicle = vehicle;
        this.searches = searches;
        this.blocks = new SeenBlocks(blocks);
        this.fitter = new LaneFitter(this.blocks, vehicle.halfWidth());
        this.body = new VehicleBody(this.blocks, vehicle, MARGIN);
        this.tail = new VehicleBody(this.blocks, vehicle, 0);
        this.turnBack = route.turnBackFrom(from);
        // Short of the end of the road, with room to swing round.
        double to = turnBack == null ? route.length() : Math.max(from, turnBack - vehicle.ahead() - SWING);
        List<Point> points = new ArrayList<>();
        for (double along = from; along < to; along += STEP) {
            points.add(route.lanePoint(along, vehicle.halfWidth()));
        }
        points.add(route.lanePoint(to, vehicle.halfWidth()));
        this.lane = rounded(points);
        this.rights = LaneFitter.rights(lane);
        this.offsets = new double[lane.size()];
        this.floors = new double[lane.size()];
        this.tight = new boolean[lane.size()];
        lay(0);
    }

    /**
     * Looks over the blocks ahead when it is time to, and moves the line round what stands there.
     *
     * @param again   whether the vehicle stands before something, to look again and search from where it is
     * @param turning whether the vehicle has yet to turn to the way the line goes: then the line starts in the lane,
     *                and not where the vehicle is, which is mostly the lane for the other way
     * @return how far along the line the vehicle is now
     */
    double look(double along, @NotNull Point at, @NotNull Point facing, boolean again, boolean turning) {
        int here = first + line.pointAt(along);
        double past = along - line.alongOf(here - first);
        if (search != null && search.way().isDone()) {
            Search done = search;
            search = null;
            WaySearch.Way way = done.way().join();
            if (way == null) {
                noWay = wall;
            } else if (done.standing()) {
                take(way, 0, done.to());
                return 0;
            } else if (here <= done.from()) {
                take(way, done.from(), done.to());
                lay(here);
                // The rest of the line starts from another place now.
                looked = here - LOOK_EVERY;
            }
        }
        if (looked >= 0 && !again && here < looked + LOOK_EVERY) {
            return along;
        }
        blocks.forget();
        boolean fresh = here >= settled && (looked < 0 || again || Math.abs(floors[here] - at.y()) > LOST_FLOOR);
        looked = here;
        int from = Math.min(Math.max(settled, fresh ? here : here + SETTLED), lane.size() - 1);
        if (fresh) {
            Point p = lane.get(here);
            offsets[here] = turning ? 0 : (at.x() - p.x()) * rights[here].x() + (at.z() - p.z()) * rights[here].z();
            floors[here] = at.y();
        }
        int to = Math.max(from + 1, Math.min(lane.size(), here + window()));
        LaneFitter.Fit fit = fitter.fit(lane.subList(from, to), offsets[from], floors[from]);
        System.arraycopy(fit.offsets(), 0, offsets, from, to - from);
        System.arraycopy(fit.floors(), 0, floors, from, to - from);
        System.arraycopy(fit.tight(), 0, tight, from, to - from);
        lay(here);
        int tried = Math.min(lane.size(), Math.max(settled, here + (turning ? STRAIGHTENING : 1)));
        wall = tryLine(tried, here < settled ? floors[tried - 1] : at.y());
        if (again) {
            noWay = -1;
        }
        if (wall >= 0 && search == null && (noWay < 0 || Math.abs(wall - noWay) > LEAST_RUN_UP)) {
            search(here, at, facing, again);
        }
        return line.alongOf(here - first) + past;
    }

    /** The first point from {@code from} on where the whole vehicle does not fit on the line, or -1. */
    private int tryLine(int from, double floor) {
        double stands = floor;
        for (int i = from; i < end; i++) {
            double next = standAt(i, stands);
            if (Double.isNaN(next)) {
                return i;
            }
            stands = next;
            floors[i] = next;
        }
        return -1;
    }

    private double standAt(int i, double from) {
        Point facing = facing(i);
        Point p = line.points().get(i - first);
        double floor = body.stand(p.x(), p.z(), facing.x(), facing.z(), from);
        // The map has the block driven on, and not the top of it.
        return floor > from && floor > lane.get(i).y() + 1 + WaySearch.ABOVE ? Double.NaN : floor;
    }

    /** The way the vehicle faces at a point of the line, 1 long. */
    private @NotNull Point facing(int i) {
        List<Point> points = line.points();
        Point a = points.get(Math.max(0, i - first - FACING));
        Point b = points.get(Math.min(points.size() - 1, i - first + FACING));
        double length = a.distanceTo(b.x(), b.z());
        return length == 0 ? new Point(1, 0, 0) : new Point((b.x() - a.x()) / length, 0, (b.z() - a.z()) / length);
    }

    /** Starts to search for a way past the wall: from the line ahead, or when the vehicle stands, from where it is. */
    private void search(int here, @NotNull Point at, @NotNull Point facing, boolean standing) {
        int from = standing ? here
                : Math.max(Math.max(here + 2 + (int) (SEARCH_TICKS * vehicle.speed()), settled), wall - RUN_UP);
        if (!standing && from > wall - LEAST_RUN_UP) {
            // Too late to do it on the way. It stops there, and then looks again.
            return;
        }
        int fits = 0;
        int to = wall;
        while (fits < PAST && to < end - 1 && to < wall + LONGEST) {
            to++;
            fits = Double.isNaN(standAt(to, floors[Math.max(from, wall - 1)])) ? 0 : fits + 1;
        }
        List<Point> guide = new ArrayList<>();
        for (int i = from; i <= to; i++) {
            Point p = line.points().get(i - first);
            // As the map has it where the vehicle has not been tried: that is the block driven on, not the top of it.
            guide.add(new Point(p.x(), i < wall ? floors[i] : lane.get(i).y() + 1, p.z()));
        }
        Point start = standing ? at : guide.getFirst();
        Point faces = standing ? facing : facing(from);
        int reach = (int) Math.ceil(WaySearch.ASIDE + Math.max(vehicle.ahead(), vehicle.behind()) + vehicle.halfWidth());
        RoadBlocks patch = new BlockPatch(blocks, guide, reach);
        search = new Search(standing, from, to,
                CompletableFuture.supplyAsync(() -> new WaySearch(patch, vehicle).find(start, faces, guide), searches));
    }

    /** Puts a way in the place of the points from {@code from} to {@code to}. With 0 it is all there is behind. */
    private void take(@NotNull WaySearch.Way past, int from, int to) {
        List<Point> way = past.points();
        waySpeed = past.isRoomy() ? ROOMY_WAY_SPEED : WAY_SPEED;
        List<Point> joined = new ArrayList<>();
        for (int i = 0; i < from; i++) {
            joined.add(i < first ? lane.get(i) : line.points().get(i - first));
        }
        Line found = new Line(way);
        int steps = Math.max(1, (int) Math.round(found.length() / STEP));
        for (int i = 0; i <= steps; i++) {
            joined.add(found.at(found.length() * i / steps));
        }
        int start = joined.size();
        int rest = Math.min(to + 1, lane.size());
        joined.addAll(lane.subList(rest, lane.size()));
        Point[] newRights = LaneFitter.rights(joined);
        // The lane's own, as the step across from the way to it is not the way it runs.
        System.arraycopy(rights, rest, newRights, start, lane.size() - rest);
        double[] newOffsets = new double[joined.size()];
        double[] newFloors = new double[joined.size()];
        System.arraycopy(floors, 0, newFloors, 0, from);
        for (int i = from; i < start; i++) {
            newFloors[i] = joined.get(i).y();
        }
        if (start < joined.size()) {
            Point p = joined.get(start);
            Point last = way.getLast();
            newOffsets[start] = (last.x() - p.x()) * newRights[start].x() + (last.z() - p.z()) * newRights[start].z();
            newFloors[start] = last.y();
        }
        lane = joined;
        rights = newRights;
        offsets = newOffsets;
        floors = newFloors;
        tight = new boolean[joined.size()];
        this.found = from;
        settled = start;
        wall = -1;
        noWay = -1;
        if (from == 0) {
            first = 0;
            looked = -1;
            lay(0);
        }
    }

    /** Whether that far along is on a way that was searched for, or a vehicle's length before or after. */
    boolean isWay(double along) {
        return isWay(first + line.pointAt(along));
    }

    private boolean isWay(int point) {
        return settled > 0 && point >= found - FACING && point < settled + vehicle.behind();
    }

    /** Whether a way past what it stands before is being searched for. */
    boolean searching() {
        return search != null;
    }

    /** How far it can go straight back, no further than {@code most}. */
    double roomBehind(@NotNull Point at, @NotNull Point facing, double most) {
        blocks.forget();
        double floor = at.y();
        for (double back = WaySearch.MOVE; back <= most; back += WaySearch.MOVE) {
            floor = tail.stand(at.x() - facing.x() * back, at.z() - facing.z() * back, facing.x(), facing.z(), floor);
            if (Double.isNaN(floor)) {
                return back - WaySearch.MOVE;
            }
        }
        return most;
    }

    private int window() {
        return (int) (vehicle.speed() * vehicle.speed() / (2 * vehicle.braking() * BRAKES)) + BEYOND;
    }

    /** Lays the line round that point of the lane. */
    private void lay(int here) {
        first = Math.max(0, here - BEHIND);
        end = Math.min(lane.size(), here + window());
        List<Point> points = new ArrayList<>(end - first);
        for (int i = first; i < end; i++) {
            double offset = eased(i);
            Point p = lane.get(i);
            points.add(new Point(p.x() + rights[i].x() * offset, p.y(), p.z() + rights[i].z() * offset));
        }
        line = new Line(points);
        int steps = Math.max(1, points.size() - 1);
        // Never 0, for a route that is over where it starts.
        step = Math.max(1e-6, line.length() / steps);
        speeds = speeds(steps + 1);
    }

    private double eased(int i) {
        double sum = 0;
        if (i < settled) {
            return 0;
        }
        for (int j = i - EASING; j <= i + EASING; j++) {
            sum += offsets[Math.clamp(j, settled, offsets.length - 1)];
        }
        return sum / (2 * EASING + 1);
    }

    /** How far ahead of the vehicle's middle its nose meets something it cannot get round, or infinity. */
    double wall(double along) {
        return wall < first || wall >= end ? Double.POSITIVE_INFINITY : line.alongOf(wall - first) - along + vehicle.ahead();
    }

    /** What is left of the way, or infinity while its end is out of sight. */
    double left(double along) {
        return end < lane.size() ? Double.POSITIVE_INFINITY : line.length() - along;
    }

    private static @NotNull List<Point> rounded(@NotNull List<Point> lane) {
        List<Point> rounded = new ArrayList<>(lane.size());
        for (int i = 0; i < lane.size(); i++) {
            // As many each side, so that both ends stay where they are.
            int reach = Math.min(ROUNDING, Math.min(i, lane.size() - 1 - i));
            double x = 0;
            double y = 0;
            double z = 0;
            for (int j = i - reach; j <= i + reach; j++) {
                x += lane.get(j).x();
                y += lane.get(j).y();
                z += lane.get(j).z();
            }
            int n = 2 * reach + 1;
            rounded.add(new Point(x / n, y / n, z / n));
        }
        return rounded;
    }

    /** The speed to be down to at each step: what its bend allows, and no more than can be braked off by the next. */
    private double @NotNull [] speeds(int n) {
        double[] speeds = new double[n];
        speeds[n - 1] = end < lane.size() ? vehicle.speed() : 0;
        double turn = Math.toRadians(vehicle.turnRate()) * LOCK;
        for (int i = n - 2; i >= 0; i--) {
            double at = i * step;
            Point before = line.heading(at - BEND, at);
            Point after = line.heading(at, at + BEND);
            double bend = Math.toRadians(Math.abs(Angles.between(before, after))) / BEND;
            double cornering = bend == 0 ? vehicle.speed() : turn / bend;
            double most = isTight(first + i) ? Math.min(vehicle.speed(), TIGHT_SPEED) : vehicle.speed();
            if (isWay(first + i)) {
                most = Math.min(most, waySpeed);
            }
            speeds[i] = Math.min(Math.min(most, cornering), braked(speeds[i + 1], step, vehicle));
        }
        return speeds;
    }

    private boolean isTight(int point) {
        for (int i = Math.max(0, point - TIGHT_ROUND); i <= Math.min(tight.length - 1, point + TIGHT_ROUND); i++) {
            if (tight[i]) {
                return true;
            }
        }
        return false;
    }

    /** The speed from which the brakes get down to {@code speed} within {@code distance}. */
    static double braked(double speed, double distance, @NotNull AutopilotVehicle vehicle) {
        return Math.sqrt(speed * speed + 2 * vehicle.braking() * BRAKES * Math.max(0, distance));
    }

    /** The part near the vehicle. */
    @NotNull Line line() {
        return line;
    }

    /** Where to steer for, that far along: straight on past the end, so that a vehicle does not circle it. */
    @NotNull Point aim(double along) {
        double past = along - line.length();
        if (past <= 0) {
            return line.at(along);
        }
        Point end = line.at(line.length());
        Point heading = line.heading(line.length() - BEND, line.length());
        double length = Math.hypot(heading.x(), heading.z());
        return length == 0 ? end
                : new Point(end.x() + heading.x() / length * past, end.y(), end.z() + heading.z() / length * past);
    }

    double speedAt(double along) {
        double at = Math.clamp(along / step, 0, speeds.length - 1);
        int i = Math.min((int) at, speeds.length - 2);
        return i < 0 ? 0 : speeds[i] + (speeds[i + 1] - speeds[i]) * (at - i);
    }

    @Nullable Double turnBack() {
        return turnBack;
    }
}
