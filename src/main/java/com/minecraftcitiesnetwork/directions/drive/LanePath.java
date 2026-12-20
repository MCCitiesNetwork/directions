package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The line an autopilot drives along a route, with its corners rounded and moved round what stands in the way, and how
 * fast each part may be driven. Only the part near the vehicle is laid out, and it moves along with it.
 */
final class LanePath {
    private static final double STEP = 1;
    /** Points either side that each point is averaged with. */
    private static final int ROUNDING = 5;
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

    private final AutopilotVehicle vehicle;
    private final LaneFitter fitter;
    /** Where on the route it ends to turn round, or null when it goes to the route's end. */
    private final @Nullable Double turnBack;
    /** The whole lane as the road map has it. */
    private final List<Point> lane;
    private final Point[] rights;
    private final double[] offsets;
    private final double[] floors;
    private final boolean[] tight;
    /** The part looked over: the line, from point {@link #first} of the lane to before {@link #end}. */
    private Line line;
    private double[] speeds;
    private double step;
    private int first;
    private int end;
    private int looked = -1;
    private int wall = -1;

    LanePath(@NotNull RoadRoute route, double from, @NotNull AutopilotVehicle vehicle, @NotNull RoadBlocks blocks) {
        this.vehicle = vehicle;
        this.fitter = new LaneFitter(blocks, vehicle.halfWidth());
        this.turnBack = route.turnBackFrom(from);
        // Short of the end of the road, with room to swing round.
        double to = turnBack == null ? route.length() : Math.max(from, turnBack - vehicle.ahead() - SWING);
        List<Point> points = new ArrayList<>();
        for (double along = from; along < to; along += STEP) {
            points.add(route.lanePoint(along));
        }
        points.add(route.lanePoint(to));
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
     * @param turning whether the vehicle has yet to turn to the way the line goes: then the line starts in the lane,
     *                and not where the vehicle is, which is mostly the lane for the other way
     * @return how far along the line the vehicle is now
     */
    double look(double along, @NotNull Point at, boolean again, boolean turning) {
        int here = first + line.pointAt(along);
        if (looked >= 0 && !again && here < looked + LOOK_EVERY) {
            return along;
        }
        boolean fresh = looked < 0 || again || Math.abs(floors[here] - at.y()) > LOST_FLOOR;
        looked = here;
        int from = fresh ? here : Math.min(here + SETTLED, lane.size() - 1);
        if (fresh) {
            Point p = lane.get(here);
            offsets[here] = turning ? 0 : (at.x() - p.x()) * rights[here].x() + (at.z() - p.z()) * rights[here].z();
            floors[here] = at.y();
        }
        double past = along - line.alongOf(here - first);
        int to = Math.min(lane.size(), here + window());
        LaneFitter.Fit fit = fitter.fit(lane.subList(from, to), offsets[from], floors[from]);
        System.arraycopy(fit.offsets(), 0, offsets, from, to - from);
        System.arraycopy(fit.floors(), 0, floors, from, to - from);
        System.arraycopy(fit.tight(), 0, tight, from, to - from);
        // A wall before the part looked over is still there, and comes before any other.
        if (fresh || wall <= here || wall > from) {
            wall = fit.wall() < 0 ? -1 : from + fit.wall();
        }
        lay(here);
        return line.alongOf(here - first) + past;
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
        for (int j = i - EASING; j <= i + EASING; j++) {
            sum += offsets[Math.clamp(j, 0, offsets.length - 1)];
        }
        return sum / (2 * EASING + 1);
    }

    /** How far ahead of the vehicle's middle something stands that it cannot get round, or infinity. */
    double wall(double along) {
        return wall < first || wall >= end ? Double.POSITIVE_INFINITY : line.alongOf(wall - first) - along;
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
