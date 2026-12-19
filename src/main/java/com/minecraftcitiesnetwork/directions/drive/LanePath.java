package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The line an autopilot drives along a route, with its corners rounded, and how fast each part may be driven. */
final class LanePath {
    private static final double STEP = 1;
    /** Points either side that each point is averaged with. */
    private static final int ROUNDING = 5;
    /** Either side of a point, to measure the bend there. */
    private static final int BEND = 3;
    /** The share of full lock a bend may need, which leaves some to correct with. */
    static final double LOCK = 0.4;
    /** The share of the brakes planned on. */
    static final double BRAKES = 0.8;

    private final Line line;
    private final double[] speeds;
    private final double step;
    private final boolean endsInUTurn;

    LanePath(RoadRoute route, double from, AutopilotVehicle vehicle) {
        Double uTurn = uTurn(route, from);
        this.endsInUTurn = uTurn != null;
        // Short of a U-turn: at the turn itself the lane is already the one going back.
        double to = uTurn == null ? route.length() : Math.max(from, uTurn - 2);
        List<Point> lane = new ArrayList<>();
        for (double along = from; along < to; along += STEP) {
            lane.add(route.lanePoint(along));
        }
        lane.add(route.lanePoint(to));
        this.line = new Line(rounded(lane));
        int steps = Math.max(1, lane.size() - 1);
        // Never 0, for a route that is over where it starts.
        this.step = Math.max(1e-6, line.length() / steps);
        this.speeds = speeds(vehicle, steps + 1);
    }

    private static @Nullable Double uTurn(RoadRoute route, double from) {
        for (Turn turn : route.turns()) {
            if (turn.kind() == TurnKind.U_TURN && turn.at() >= from) {
                return turn.at();
            }
        }
        return null;
    }

    private static List<Point> rounded(List<Point> lane) {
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
    private double[] speeds(AutopilotVehicle vehicle, int n) {
        double[] speeds = new double[n];
        double turn = Math.toRadians(vehicle.turnRate()) * LOCK;
        for (int i = n - 2; i >= 0; i--) {
            double at = i * step;
            Point before = line.heading(at - BEND, at);
            Point after = line.heading(at, at + BEND);
            double bend = Math.toRadians(Math.abs(Angles.between(before, after))) / BEND;
            double cornering = bend == 0 ? vehicle.speed() : turn / bend;
            speeds[i] = Math.min(Math.min(vehicle.speed(), cornering), braked(speeds[i + 1], step, vehicle));
        }
        return speeds;
    }

    /** The speed from which the brakes get down to {@code speed} within {@code distance}. */
    static double braked(double speed, double distance, AutopilotVehicle vehicle) {
        return Math.sqrt(speed * speed + 2 * vehicle.braking() * BRAKES * Math.max(0, distance));
    }

    Line line() {
        return line;
    }

    /** Where to steer for, that far along: straight on past the end, so that a vehicle does not circle it. */
    Point aim(double along) {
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

    boolean endsInUTurn() {
        return endsInUTurn;
    }
}
