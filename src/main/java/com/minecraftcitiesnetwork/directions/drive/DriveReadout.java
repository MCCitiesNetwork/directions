package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What to show a driver.
 *
 * @param turn     the turn for TURN_IN and TURN_NOW, else null
 * @param distance the distance the message is about
 * @param left     the distance left to the destination
 * @param bearing  the side the destination is on for ARRIVING, else null
 */
public record DriveReadout(@NotNull Kind kind, @Nullable Turn turn, double distance, double left,
        @Nullable Bearing bearing) {
    /** STRAIGHT is the ordinary arrow, with no road to speak of. */
    public enum Kind { STRAIGHT, HEAD_TO_ROAD, CONTINUE, TURN_IN, TURN_NOW, ARRIVING }

    private static final double NOW = 10;
    private static final double LEAST_WARNING = 40;
    private static final double ARROW_SECONDS = 0.7;
    private static final double MIN_ARROW = 8;
    private static final double MAX_ARROW = 30;
    private static final double MIN_TRAIL = 40;
    private static final double MAX_TRAIL = 120;
    private static final double TRAIL_SPACING = 2;
    /** The stretch marked as the turn, so a driver sees where it goes. */
    private static final double TURN_BEFORE = 12;
    private static final double TURN_AFTER = 24;

    /**
     * @param facing where the player looks
     * @param target the destination
     * @param direct the distance to it in a straight line
     */
    public static @NotNull DriveReadout of(@NotNull DrivePolicy policy, @NotNull DriveSettings settings,
            @NotNull Point player, @NotNull Point facing,
                                  @NotNull Point target, double direct) {
        return switch (policy.state()) {
            case WAITING, CLOSE, NO_ROUTE -> new DriveReadout(Kind.STRAIGHT, null, direct, direct, null);
            case OFF_NETWORK -> new DriveReadout(Kind.HEAD_TO_ROAD, null, policy.nearestRoad().offset(), direct, null);
            case FINISHED -> new DriveReadout(Kind.ARRIVING, null, direct, direct, Bearing.of(facing, player, target));
            case FOLLOWING -> following(policy, settings);
        };
    }

    private static @NotNull DriveReadout following(@NotNull DrivePolicy policy, @NotNull DriveSettings settings) {
        RoadRoute route = policy.route();
        double along = policy.along();
        double left = route.remaining(along) + route.walk();
        Turn turn = route.nextTurn(along);
        if (turn == null) {
            return new DriveReadout(Kind.CONTINUE, null, route.remaining(along), left, null);
        }
        double distance = Math.max(0, turn.at() - along);
        if (distance < NOW) {
            return new DriveReadout(Kind.TURN_NOW, turn, distance, left, null);
        }
        boolean near = distance <= Math.max(LEAST_WARNING, policy.speed() * settings.turnWarningSeconds());
        return new DriveReadout(near ? Kind.TURN_IN : Kind.CONTINUE, near ? turn : null, distance, left, null);
    }

    /** Where the arrow points. */
    public static @NotNull Point arrow(@NotNull DrivePolicy policy, @NotNull Point target) {
        return switch (policy.state()) {
            case FOLLOWING -> policy.route().lanePoint(
                    policy.along() + Math.clamp(policy.speed() * ARROW_SECONDS, MIN_ARROW, MAX_ARROW));
            case OFF_NETWORK -> policy.nearestRoad().point();
            case WAITING, CLOSE, NO_ROUTE, FINISHED -> target;
        };
    }

    /**
     * The road ahead, a point every 2 blocks, with the points through the next turn marked.
     *
     * @param turnFrom the first point of the turn
     * @param turnTo   the point after its last; the same as turnFrom when no turn is in sight
     */
    public record Trail(@NotNull List<Point> points, int turnFrom, int turnTo) {
    }

    /** Empty when there is no route to follow. */
    public static @NotNull Trail trail(@NotNull DrivePolicy policy, @NotNull DriveSettings settings) {
        if (policy.state() != DrivePolicy.State.FOLLOWING) {
            return new Trail(List.of(), 0, 0);
        }
        double end = Math.min(policy.route().length(),
                policy.along() + Math.clamp(policy.speed() * settings.trailSeconds(), MIN_TRAIL, MAX_TRAIL));
        List<Point> points = new ArrayList<>();
        Turn turn = policy.route().nextTurn(policy.along());
        int turnFrom = 0;
        int turnTo = 0;
        // Counted from the start of the route, so the points stay where they are as the player moves.
        for (double at = Math.ceil(policy.along() / TRAIL_SPACING) * TRAIL_SPACING; at <= end; at += TRAIL_SPACING) {
            if (turn != null && at < turn.at() - TURN_BEFORE) {
                turnFrom = points.size() + 1;
            }
            points.add(policy.route().lanePoint(at));
            if (turn != null && at <= turn.until() + TURN_AFTER) {
                turnTo = points.size();
            }
        }
        return new Trail(points, Math.min(turnFrom, turnTo), turnTo);
    }
}
