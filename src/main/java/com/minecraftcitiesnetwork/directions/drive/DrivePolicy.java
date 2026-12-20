package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.Bounds;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.LongConsumer;

/** Follows one player's drive: when to search for a route, how far along it they are, and when it is over. */
public final class DrivePolicy {
    public enum State {
        /** Where to leave the road is still being worked out. */
        WAITING,
        /** Too near the destination for a road route. */
        CLOSE,
        /** No road near the player. */
        OFF_NETWORK,
        NO_ROUTE,
        FOLLOWING,
        /** At the end of the route; the player may be looking for somewhere to stop. */
        FINISHED
    }

    private static final double TELEPORT = 64;
    private static final int SPEED_TICKS = 10;
    private static final int TICKS_PER_SECOND = 20;
    /** Less movement than this over {@link #SPEED_TICKS} is standing still. */
    private static final double MOVING = 1;
    private static final double LEAVE = 200;
    private static final long RETRY_MILLIS = 10_000;
    private static final long SEARCH_GAP_MILLIS = 1000;
    private static final long OFF_MILLIS = 1000;
    private static final double BACKWARDS = 25;
    private static final double END = 15;
    private static final double CLOSE_BY = 40;

    private final RoadNetwork network;
    private final Bounds destination;
    private final LongConsumer searched;
    private final Deque<Point> recent = new ArrayDeque<>();
    private @Nullable List<RoadEnd> ends;
    private State state = State.WAITING;
    private @Nullable Point anchor;
    private @Nullable RoadRoute route;
    private @Nullable RoadPosition nearestRoad;
    private double along;
    private double furthest;
    private long offSince = -1;
    private long lastSearch;
    private boolean tellNoRoute;
    private boolean toldNoRoute;

    /** @param searched told how many nanoseconds each route search took */
    public DrivePolicy(@NotNull RoadNetwork network, @NotNull Bounds destination, @NotNull LongConsumer searched) {
        this.network = network;
        this.destination = destination;
        this.searched = searched;
    }

    /** Where the road can be left for the destination. Nothing is searched for until this is known. */
    public void ends(@NotNull List<RoadEnd> ends) {
        this.ends = ends;
    }

    /** Call once a tick. */
    public void tick(long now, @NotNull Point player) {
        boolean jumped = !recent.isEmpty() && recent.getLast().distanceTo(player.x(), player.z()) > TELEPORT;
        if (jumped) {
            recent.clear();
        }
        recent.addLast(player);
        if (recent.size() > SPEED_TICKS + 1) {
            recent.removeFirst();
        }
        if (ends == null) {
            return;
        }
        switch (state) {
            case WAITING -> search(now, player);
            case CLOSE, FINISHED -> {
                if (anchor.distanceTo(player.x(), player.z()) > LEAVE) {
                    search(now, player);
                }
            }
            case NO_ROUTE -> {
                if (jumped || now - lastSearch >= RETRY_MILLIS || anchor.distanceTo(player.x(), player.z()) > LEAVE) {
                    search(now, player);
                }
            }
            case OFF_NETWORK -> {
                nearestRoad = network.nearest(player.x(), player.z());
                if (jumped || (now - lastSearch >= SEARCH_GAP_MILLIS
                        && !RoadSearch.starts(network, player, heading()).isEmpty())) {
                    search(now, player);
                }
            }
            case FOLLOWING -> follow(now, player, jumped);
        }
    }

    private void follow(long now, @NotNull Point player, boolean jumped) {
        if (jumped) {
            search(now, player);
            return;
        }
        Line.Near near = route.nearest(along, player.x(), player.z(), heading());
        // Turned round on a dead end, they are on the other leg of it: not further back on this one.
        furthest = route.turnsBackBetween(along, near.along()) ? near.along() : Math.max(furthest, near.along());
        along = near.along();
        boolean off = !RoadSearch.isOn(route.widthAt(along), near.distance())
                || !RoadSearch.isLevel(near.point(), player) || furthest - along >= BACKWARDS;
        if (!off) {
            offSince = -1;
            if (route.remaining(along) <= END) {
                enter(State.FINISHED, route.line().at(route.length()));
            }
        } else if (offSince < 0) {
            offSince = now;
        } else if (now - offSince >= OFF_MILLIS && now - lastSearch >= SEARCH_GAP_MILLIS) {
            search(now, player);
        }
    }

    private void search(long now, @NotNull Point player) {
        if (RoadEnds.distance(destination, player) < CLOSE_BY) {
            enter(State.CLOSE, new Point((destination.minX() + destination.maxX() + 1) / 2.0, player.y(),
                    (destination.minZ() + destination.maxZ() + 1) / 2.0));
            return;
        }
        lastSearch = now;
        List<RoadPosition> starts = RoadSearch.starts(network, player, heading());
        if (starts.isEmpty()) {
            enter(State.OFF_NETWORK, player);
            nearestRoad = network.nearest(player.x(), player.z());
            return;
        }
        long began = System.nanoTime();
        RoadSearch.Found found = RoadSearch.find(network, starts, ends);
        searched.accept(System.nanoTime() - began);
        if (found == null) {
            enter(State.NO_ROUTE, player);
            tellNoRoute |= !toldNoRoute;
            toldNoRoute = true;
        } else {
            enter(State.FOLLOWING, player);
            route = found.route();
        }
    }

    private void enter(@NotNull State next, @NotNull Point from) {
        state = next;
        anchor = from;
        route = null;
        nearestRoad = null;
        along = 0;
        furthest = 0;
        offSince = -1;
    }

    /** Which way the player has been moving, or null when they are standing still. */
    private @Nullable Point heading() {
        Point from = recent.getFirst();
        Point to = recent.getLast();
        return to.distanceTo(from.x(), from.z()) < MOVING ? null : new Point(to.x() - from.x(), 0, to.z() - from.z());
    }

    public @NotNull State state() {
        return state;
    }

    /** The route, while following one. */
    public @Nullable RoadRoute route() {
        return route;
    }

    /** How far along the route the player is. */
    public double along() {
        return along;
    }

    /** Blocks a second, over the last half second. */
    public double speed() {
        if (recent.size() < 2) {
            return 0;
        }
        Point from = recent.getFirst();
        return recent.getLast().distanceTo(from.x(), from.z()) * TICKS_PER_SECOND / (recent.size() - 1);
    }

    /** The road to head for, while off the network. */
    public @Nullable RoadPosition nearestRoad() {
        return nearestRoad;
    }

    /** True once, when there is first no route. */
    public boolean takeNoRouteMessage() {
        boolean tell = tellNoRoute;
        tellNoRoute = false;
        return tell;
    }
}
