package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Decides what to say to a driver in chat, and says each thing once. One per trip, so getting out and back in repeats nothing. */
public final class DriveCues {
    /** Something to say. */
    public sealed interface Cue {
        /** @param first whether it is the trip's first route */
        record Route(@NotNull RoadRoute route, boolean first) implements Cue {
        }

        record Coming(@NotNull Turn turn, double distance) implements Cue {
        }

        record Arriving(@NotNull Bearing bearing, double distance) implements Cue {
        }
    }

    /** New routes are not mentioned more often than this: beside a road they can come once a second. */
    private static final long ROUTE_GAP_MILLIS = 5000;
    private static final double SAME_PLACE = 5;
    /** A turn is not said again until it has been out of view this long, as when the driver comes round again. */
    private static final long FORGET_MILLIS = 20_000;

    /** A turn already said. Known by its place, because a new route can lead to the same turn. */
    private static final class Said {
        final Point at;
        final TurnKind kind;
        long inView;

        Said(@NotNull Point at, @NotNull TurnKind kind, long inView) {
            this.at = at;
            this.kind = kind;
            this.inView = inView;
        }
    }

    private @Nullable RoadRoute seen;
    private @Nullable RoadRoute told;
    private long toldAt;
    private final List<Said> said = new ArrayList<>();
    private boolean arrived;

    /** What to say this tick, or null. */
    public @Nullable Cue next(long nowMillis, @NotNull DrivePolicy policy, @NotNull DriveReadout readout) {
        RoadRoute route = policy.route();
        if (route != null && route != seen) {
            seen = route;
            arrived = false;
            boolean first = told == null;
            if (first || (nowMillis - toldAt >= ROUTE_GAP_MILLIS && !isRestOf(told, route))) {
                told = route;
                toldAt = nowMillis;
                return new Cue.Route(route, first);
            }
        }
        if (readout.kind() == DriveReadout.Kind.ARRIVING && !arrived) {
            arrived = true;
            return new Cue.Arriving(readout.bearing(), readout.distance());
        }
        return route == null || readout.turn() == null ? null : coming(nowMillis, route, readout);
    }

    /** Whether a route is the way already told, from the same place or further along it. */
    private static boolean isRestOf(@NotNull RoadRoute told, @NotNull RoadRoute route) {
        List<DirectedRoad> before = told.stretches().stream().map(RoadRoute.Stretch::road).toList();
        List<DirectedRoad> now = route.stretches().stream().map(RoadRoute.Stretch::road).toList();
        Point end = told.line().at(told.length());
        return now.size() <= before.size() && before.subList(before.size() - now.size(), before.size()).equals(now)
                && route.line().at(route.length()).distanceTo(end.x(), end.z()) < SAME_PLACE;
    }

    private @Nullable Cue coming(long nowMillis, @NotNull RoadRoute route, @NotNull DriveReadout readout) {
        Turn turn = readout.turn();
        Point at = route.line().at(turn.at());
        said.removeIf(s -> nowMillis - s.inView > FORGET_MILLIS);
        for (Said s : said) {
            if (s.kind == turn.kind() && s.at.distanceTo(at.x(), at.z()) < SAME_PLACE) {
                s.inView = nowMillis;
                return null;
            }
        }
        said.add(new Said(at, turn.kind(), nowMillis));
        return new Cue.Coming(turn, readout.distance());
    }
}
