package com.minecraftcitiesnetwork.directions.drive;

import java.util.concurrent.Executor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Drives one vehicle along its route, and decides when to stop. Knows nothing of Bukkit. */
public final class DriveAutopilot {
    /** Why it would not start. */
    public enum Refusal {
        UNAVAILABLE, NO_PERMISSION, NO_DESTINATION, NOT_DRIVING, NOT_ALLOWED, CLOSE_BY, NO_ROUTE, OFF_ROAD
    }

    /** Why it stopped. */
    public enum Stop {
        ARRIVED, TURN_ROUND, LOST, BLOCKED, STUCK, TAKEN_OVER, NO_ENGINE, FAILED;

        /** Whether the driver may want it back on from here. */
        public boolean resumes() {
            return this != ARRIVED && this != NO_ENGINE && this != FAILED;
        }
    }

    /** What it is at, for whoever looks into a drive. */
    public enum Doing {
        DRIVING,
        /** Along a way that was searched for. */
        WAY,
        /** Standing before something. */
        WAITING,
        BACKING,
        /** Coming to a standstill, to end or to turn round. */
        STOPPING
    }

    /** Left between the nose and whatever it stops behind. */
    static final double GAP = 3;
    private static final double OFF_ROAD = 2;
    /** Further than this off the way to go, it turns round before anything else. */
    private static final double MOST_TURN = 60;
    /** Further than this off the point aimed at, it turns left, across the road, and not over the kerb. */
    private static final double BEHIND = 150;
    /** This near a dead end, a wall across the road is as good a place to turn round as the end. */
    private static final double NEAR_END = 48;
    /** How far ahead it steers for, standing and for each tick's travel: further cuts corners, and nearer weaves. */
    private static final double AIM = 2.4;
    private static final double AIM_TICKS = 5;
    /** How far ahead the point is that it must still be able to turn to at its speed. */
    private static final double SPEED_AIM = 4;
    private static final double SPEED_AIM_TICKS = 6;
    /** How far ahead it steers for along a way past something, where there is no room to cut a corner. */
    private static final double WAY_AIM = 1.5;
    private static final double WAY_AIM_TICKS = 3;
    /** The length of line that shows which way it goes. */
    private static final double HEADING = 4;
    /** With no more than this left before something, it stands for it. */
    private static final double BEFORE = 4;
    /** Ticks to turn to face the point aimed at. */
    private static final double TURN_TICKS = 3;
    /** The share of full lock planned on while it turns to face that point. */
    private static final double TURNING_LOCK = 0.64;
    private static final double STANDING = 1e-3;
    private static final double AT_END = 3;
    private static final int BLOCKED_TICKS = 200;
    /** Ticks between looks at what it waits for. */
    private static final int LOOK_AGAIN = 20;
    private static final int STUCK_TICKS = 20;
    /** How far it backs up to try again, and how often before it gives up within {@link #SAME_PLACE} of there. */
    private static final double BACK_UP = 6;
    private static final int BACK_UPS = 3;
    private static final double SAME_PLACE = 12;
    /** Kept free behind it, and the least room that backing up is worth it for. */
    private static final double TAIL_GAP = 0.5;
    private static final double LEAST_BACK_UP = 1;
    /** Vehicles coast this much less than they brake. */
    private static final double COASTING = 3.5;
    private static final double STUCK_DISTANCE = 0.25;
    /** At this speed it is well past {@link #STUCK_DISTANCE} in {@link #STUCK_TICKS}, unless it is held. */
    private static final double GETS_ON = 2 * STUCK_DISTANCE / STUCK_TICKS;
    /** However it comes about, it gives up after this many ticks within {@link #GETTING_ON} of one place. */
    private static final int IDLE_TICKS = 400;
    private static final double GETTING_ON = 1;

    private final AutopilotVehicle vehicle;
    private final RoadBlocks blocks;
    private final Executor searches;
    private @Nullable LanePath path;
    private @Nullable RoadRoute route;
    /** The route to take once it stands, for one that goes back the way it came. */
    private @Nullable RoadRoute next;
    private double nextFrom;
    private double along;
    private double speed;
    private @Nullable Stop stop;
    private boolean done;
    private int blocked;
    private int pushing;
    private @Nullable Point pushedFrom;
    private @Nullable Point idleFrom;
    private int idle;
    /** Where it began to back up, or null while it does not. */
    private @Nullable Point backingFrom;
    private @Nullable Point backedFrom;
    private int backUps;
    /** Whether it has backed up and is to search for a way from where it stands now. */
    private boolean retry;

    /** @param searches where to search for ways past what stands on the road, off the caller's thread */
    public DriveAutopilot(@NotNull AutopilotVehicle vehicle, @NotNull RoadBlocks blocks, @NotNull Executor searches) {
        this.vehicle = vehicle;
        this.blocks = blocks;
        this.searches = searches;
    }

    /** Why it cannot drive this route from here, or null when it can. */
    public static @Nullable Refusal refusal(@Nullable RoadRoute route, double along, @NotNull Point at) {
        if (route == null) {
            return Refusal.NO_ROUTE;
        }
        boolean off = route.nearest(along, at.x(), at.z(), null).distance() > route.widthAt(along) / 2 + OFF_ROAD;
        return off ? Refusal.OFF_ROAD : null;
    }

    private static boolean faces(@NotNull Line line, double along, @NotNull Point facing) {
        // The last of the line at its end, past which it has no direction.
        double from = Math.min(along, line.length() - HEADING);
        return Math.abs(Angles.between(facing, line.heading(from, from + HEADING))) <= MOST_TURN;
    }

    /** Takes this route, from where the vehicle is on it. It turns round first if the route goes the other way. */
    public void follow(@NotNull RoadRoute route, double from) {
        this.route = route;
        next = null;
        path = new LanePath(route, from, vehicle, blocks, searches);
        along = 0;
        backingFrom = null;
        retry = false;
    }

    /** Takes a new route: at once if it goes the way the vehicle faces, and once it stands if it has to turn round. */
    public void reroute(@NotNull RoadRoute route, double from, @NotNull Point facing) {
        if (stop != null) {
            return;
        }
        if (faces(route.line(), from, facing)) {
            follow(route, from);
        } else {
            next = route;
            nextFrom = from;
        }
    }

    /** Brakes to a standstill in its lane. {@link #done()} once it stands. */
    public void finish(@NotNull Stop why) {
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
    public @NotNull Line lane() {
        return path.line();
    }

    /** How far along {@link #lane()} it is. */
    public double along() {
        return along;
    }

    /** Whether it is backing up, and needs to know what is behind it. */
    public boolean backing() {
        return backingFrom != null;
    }

    /** How far ahead on its lane it no longer fits, or infinity. */
    public double wall() {
        return path.wall(along) - vehicle.ahead();
    }

    public @NotNull Doing doing() {
        if (backing()) {
            return Doing.BACKING;
        }
        if (stop != null || next != null) {
            return Doing.STOPPING;
        }
        if (blocked > 0) {
            return Doing.WAITING;
        }
        return path.isWay(along) ? Doing.WAY : Doing.DRIVING;
    }

    /** How far ahead of its nose it must see to stop in time. */
    public double sight() {
        return speed * speed / (2 * vehicle.braking() * LanePath.BRAKES) + GAP + AIM;
    }

    /**
     * Its controls for this tick.
     *
     * @param clear  how far its nose can go before it meets something, or infinity
     * @param behind how far its tail can, which only counts while {@link #backing()}
     */
    public @NotNull AutopilotControls tick(@NotNull Point at, @NotNull Point facing, double speed, double clear,
            double behind) {
        this.speed = speed;
        boolean standing = Math.abs(speed) < STANDING;
        if (idleFrom == null || idleFrom.distanceTo(at.x(), at.z()) > GETTING_ON) {
            idleFrom = at;
            idle = 0;
        } else if (++idle >= IDLE_TICKS) {
            finish(Stop.STUCK);
        }
        if (standing && next != null && stop == null) {
            follow(next, next.line().nearest(at.x(), at.z(), nextFrom, nextFrom + 2 * NEAR_END).along());
        }
        if (backingFrom != null) {
            if (stop == null && next == null && !backedUp(at, facing, speed, behind, standing)) {
                return new AutopilotControls(backwards(at, facing, speed, behind), 0);
            }
            backingFrom = null;
        }
        Line line = path.line();
        // Never back: in a hairpin the lane just driven is as near as the one to take.
        along = line.nearest(at.x(), at.z(), along, along + AIM + 2 * speed).along();
        boolean turning = !faces(line, along, facing);
        boolean again = retry || (blocked > 0 && blocked % LOOK_AGAIN == 0 && !path.searching());
        retry = false;
        along = path.look(along, at, facing, again, turning);

        double wall = path.wall(along) - vehicle.ahead() - GAP;
        double left = path.left(along);
        if (standing && !turning && stop == null) {
            if (path.turnBack() != null && (left <= AT_END || (left <= NEAR_END && wall <= BEFORE))) {
                // Next tick. Both ways are the same road, so the way back is as far past the turn as this is before it.
                next = route;
                nextFrom = path.turnBack();
            } else if (left <= AT_END) {
                finish(Stop.ARRIVED);
            }
        }
        double open = Math.min(clear - GAP, wall);
        blocked = standing && open <= BEFORE ? blocked + 1 : 0;
        if (blocked == 2 * LOOK_AGAIN && wall <= BEFORE && !turning && stop == null && backUps == 0) {
            backUp(at, facing, behind);
        }
        if (blocked >= BLOCKED_TICKS) {
            finish(turning ? Stop.TURN_ROUND : Stop.BLOCKED);
        }
        Point aim = path.aim(along + (path.isWay(along) ? WAY_AIM + WAY_AIM_TICKS * speed
                : AIM + AIM_TICKS * speed));
        double off = off(at, facing, aim);
        if (off > BEHIND) {
            off -= 360;
        }
        Point further = path.aim(along + SPEED_AIM + SPEED_AIM_TICKS * speed);
        double target = stop != null || next != null ? 0 : Math.min(turning(at, facing, further),
                Math.min(path.speedAt(along + speed), LanePath.braked(0, open - speed, vehicle)));
        double throttle = throttle(speed, target);
        if (stuck(at, throttle > 0 || speed > GETS_ON)) {
            if (!backUp(at, facing, behind)) {
                finish(turning ? Stop.TURN_ROUND : Stop.STUCK);
            }
            throttle = throttle(speed, 0);
        }
        done = stop != null && standing;
        return new AutopilotControls(throttle, done ? 0 : Math.clamp(off / (TURN_TICKS * vehicle.turnRate()), -1, 1));
    }

    /** Starts to back up, unless it has done so too often here or has no room to. */
    private boolean backUp(@NotNull Point at, @NotNull Point facing, double behind) {
        if (backedFrom == null || backedFrom.distanceTo(at.x(), at.z()) > SAME_PLACE) {
            backedFrom = at;
            backUps = 0;
        }
        if (backUps >= BACK_UPS || Math.min(behind, path.roomBehind(at, facing, BACK_UP)) - TAIL_GAP < LEAST_BACK_UP) {
            return false;
        }
        backUps++;
        backingFrom = at;
        pushedFrom = at;
        pushing = 0;
        return true;
    }

    /** Reverses while there is further to go than it takes to stop. */
    private double backwards(@NotNull Point at, @NotNull Point facing, double speed, double behind) {
        double left = Math.min(BACK_UP - backingFrom.distanceTo(at.x(), at.z()),
                Math.min(behind, path.roomBehind(at, facing, BACK_UP)) - TAIL_GAP);
        double stopping = speed * speed / (2 * vehicle.braking() / COASTING);
        return speed > 0 || left > stopping - speed ? -1 : 0;
    }

    /** Whether it has backed up as far as it will, and stands. Then it looks for a way from there. */
    private boolean backedUp(@NotNull Point at, @NotNull Point facing, double speed, double behind, boolean standing) {
        boolean held = stuck(at, speed <= 0);
        if (!standing || (!held && backwards(at, facing, speed, behind) < 0)) {
            return false;
        }
        if (backingFrom.distanceTo(at.x(), at.z()) < STUCK_DISTANCE) {
            // Held at both ends.
            backUps = BACK_UPS;
        }
        Line line = path.line();
        along = line.nearest(at.x(), at.z(), along - 2 * BACK_UP, along).along();
        pushedFrom = null;
        blocked = 0;
        retry = true;
        return true;
    }

    private double throttle(double speed, double target) {
        // What coasting loses in a tick, about: less than that over is not worth the brakes.
        double slack = vehicle.braking() / 4;
        if (speed > target + slack || (target == 0 && speed > 0)) {
            return -1;
        }
        return speed < target - slack ? 1 : 0;
    }

    /** The degrees that point is off its nose, or 0 when it is there. */
    private static double off(@NotNull Point at, @NotNull Point facing, @NotNull Point to) {
        return to.distanceTo(at.x(), at.z()) < 1 ? 0
                : Angles.between(facing, new Point(to.x() - at.x(), 0, to.z() - at.z()));
    }

    /** The speed at which it can still turn to that point. */
    private double turning(@NotNull Point at, @NotNull Point facing, @NotNull Point to) {
        double distance = Math.max(1, to.distanceTo(at.x(), at.z()));
        double sine = Math.sin(Math.toRadians(Math.min(90, Math.abs(off(at, facing, to)))));
        return Math.toRadians(vehicle.turnRate()) * TURNING_LOCK * distance / (2 * Math.max(1e-6, sine));
    }

    /** @param moving whether it should be getting on: held in place, a vehicle may still say it has its speed */
    private boolean stuck(@NotNull Point at, boolean moving) {
        if (!moving || pushedFrom == null || pushedFrom.distanceTo(at.x(), at.z()) > STUCK_DISTANCE) {
            pushedFrom = at;
            pushing = 0;
            return false;
        }
        return ++pushing >= STUCK_TICKS;
    }
}
