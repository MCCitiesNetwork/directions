package com.minecraftcitiesnetwork.directions.drive;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/** Drives one vehicle along its route, and decides when to stop. Knows nothing of Bukkit. */
public final class DriveAutopilot {
    /** Why it would not start. */
    public enum Refusal {
        UNAVAILABLE, NO_PERMISSION, NO_DESTINATION, NOT_DRIVING, NOT_ALLOWED, CLOSE_BY, NO_ROUTE, OFF_ROAD, WRONG_WAY
    }

    /** Why it stopped. */
    public enum Stop {
        ARRIVED, TURN_ROUND, LOST, BLOCKED, STUCK, TAKEN_OVER, NO_ENGINE, FAILED;

        /** Whether the driver may want it back on from here. */
        public boolean resumes() {
            return this != ARRIVED && this != NO_ENGINE && this != FAILED;
        }
    }

    /** Left between the nose and whatever it stops behind. */
    static final double GAP = 3;
    private static final double OFF_ROAD = 2;
    private static final double MOST_TURN = 60;
    private static final double AIM = 4;
    private static final double AIM_TICKS = 6;
    /** Ticks to turn to face the point aimed at. */
    private static final double TURN_TICKS = 5;
    /** The share of full lock planned on while it turns to face that point. */
    private static final double TURNING_LOCK = 0.5;
    private static final double STANDING = 1e-3;
    private static final double AT_END = 3;
    private static final int BLOCKED_TICKS = 200;
    /** Ticks between looks at what it waits for. */
    private static final int LOOK_AGAIN = 20;
    private static final int STUCK_TICKS = 60;
    private static final double STUCK_DISTANCE = 0.25;

    private final AutopilotVehicle vehicle;
    private final RoadBlocks blocks;
    private @Nullable LanePath path;
    private double along;
    private double speed;
    private @Nullable Stop stop;
    private boolean done;
    private int blocked;
    private int pushing;
    private @Nullable Point pushedFrom;

    public DriveAutopilot(AutopilotVehicle vehicle, RoadBlocks blocks) {
        this.vehicle = vehicle;
        this.blocks = blocks;
    }

    /** The name of a {@link Refusal} or a {@link Stop} in lang.yml. */
    public static String key(Enum<?> reason) {
        return reason.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** Why it cannot drive this route from here, or null when it can. */
    public static @Nullable Refusal refusal(@Nullable RoadRoute route, double along, Point at, Point facing) {
        if (route == null) {
            return Refusal.NO_ROUTE;
        }
        if (route.nearest(along, at.x(), at.z()).distance() > route.widthAt(along) / 2 + OFF_ROAD) {
            return Refusal.OFF_ROAD;
        }
        return faces(route, along, facing) ? null : Refusal.WRONG_WAY;
    }

    private static boolean faces(RoadRoute route, double along, Point facing) {
        return Math.abs(Angles.between(facing, route.line().heading(along, along + AIM))) <= MOST_TURN;
    }

    /** Takes this route, from where the vehicle is on it. */
    public void follow(RoadRoute route, double from) {
        path = new LanePath(route, from, vehicle, blocks);
        along = 0;
    }

    /** Takes a new route if it goes the way the vehicle faces, and stops if it does not. */
    public void reroute(RoadRoute route, double from, Point facing) {
        if (stop != null) {
            return;
        }
        if (faces(route, from, facing)) {
            follow(route, from);
        } else {
            finish(Stop.LOST);
        }
    }

    /** Brakes to a standstill in its lane. {@link #done()} once it stands. */
    public void finish(Stop why) {
        if (stop == null) {
            stop = why;
        }
    }

    /** Why it stopped or is stopping, or null while it drives. */
    public @Nullable Stop stop() {
        return stop;
    }

    /** Whether it stands still and has nothing more to do. */
    public boolean done() {
        return done;
    }

    /** The line it drives, near it. */
    public Line lane() {
        return path.line();
    }

    /** How far along {@link #lane()} it is. */
    public double along() {
        return along;
    }

    /** How far ahead of its nose it must see to stop in time. */
    public double sight() {
        return speed * speed / (2 * vehicle.braking() * LanePath.BRAKES) + GAP + AIM;
    }

    /**
     * Its controls for this tick.
     *
     * @param clear how far its nose can go before it meets something, or infinity
     */
    public AutopilotControls tick(Point at, Point facing, double speed, double clear) {
        this.speed = speed;
        Line line = path.line();
        // Never back: in a hairpin the lane just driven is as near as the one to take.
        along = line.nearest(at.x(), at.z(), along, along + AIM + 2 * speed).along();
        boolean standing = Math.abs(speed) < STANDING;
        along = path.look(along, at, blocked > 0 && blocked % LOOK_AGAIN == 0);

        if (standing && path.left(along) <= AT_END) {
            finish(path.endsInUTurn() ? Stop.TURN_ROUND : Stop.ARRIVED);
        }
        double open = Math.min(clear, path.wall(along) - vehicle.ahead()) - GAP;
        blocked = standing && open <= AIM ? blocked + 1 : 0;
        if (blocked >= BLOCKED_TICKS) {
            finish(Stop.BLOCKED);
        }
        Point aim = path.aim(along + AIM + AIM_TICKS * speed);
        double distance = aim.distanceTo(at.x(), at.z());
        double off = distance < 1 ? 0 : Angles.between(facing, new Point(aim.x() - at.x(), 0, aim.z() - at.z()));
        double target = stop != null ? 0 : Math.min(turning(distance, off),
                Math.min(path.speedAt(along + speed), LanePath.braked(0, open - speed, vehicle)));
        double throttle = throttle(speed, target);
        if (stuck(at, throttle)) {
            finish(Stop.STUCK);
            throttle = throttle(speed, 0);
        }
        done = stop != null && standing;
        return new AutopilotControls(throttle, done ? 0 : Math.clamp(off / (TURN_TICKS * vehicle.turnRate()), -1, 1));
    }

    private double throttle(double speed, double target) {
        // What coasting loses in a tick, about: less than that over is not worth the brakes.
        double slack = vehicle.braking() / 4;
        if (speed > target + slack || (target == 0 && speed > 0)) {
            return -1;
        }
        return speed < target - slack ? 1 : 0;
    }

    /** The speed at which it can still turn to a point that far away and that many degrees off its nose. */
    private double turning(double distance, double off) {
        double sine = Math.sin(Math.toRadians(Math.min(90, Math.abs(off))));
        return Math.toRadians(vehicle.turnRate()) * TURNING_LOCK * distance / (2 * Math.max(1e-6, sine));
    }

    private boolean stuck(Point at, double throttle) {
        if (throttle <= 0 || pushedFrom == null || pushedFrom.distanceTo(at.x(), at.z()) > STUCK_DISTANCE) {
            pushedFrom = at;
            pushing = 0;
            return false;
        }
        return ++pushing >= STUCK_TICKS;
    }
}
