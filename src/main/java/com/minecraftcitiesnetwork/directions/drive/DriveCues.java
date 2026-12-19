package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Decides what to say to a driver in chat, and says each thing once. One per trip, so getting out and back in repeats nothing. */
public final class DriveCues {
    /** Something to say. */
    public sealed interface Cue {
        /** @param first the trip's first route, worth listing in full */
        record Route(RoadRoute route, boolean first) implements Cue {
        }

        /** @param then a turn that follows too closely to be announced on its own, or null */
        record Coming(Turn turn, double distance, @Nullable Turn then) implements Cue {
        }

        record Arriving(Bearing bearing, double distance) implements Cue {
        }
    }

    /** New routes are not mentioned more often than this: beside a road they can come once a second. */
    private static final long ROUTE_GAP_MILLIS = 5000;
    private static final double THEN = 40;
    private static final double SAME_PLACE = 5;
    /** A turn is not said again until it has been out of view this long, as when the driver comes round again. */
    private static final long FORGET_MILLIS = 20_000;

    /** A turn already said. Known by its place, because a new route can lead to the same turn. */
    private static final class Said {
        final Point at;
        final TurnKind kind;
        long inView;

        Said(Point at, TurnKind kind, long inView) {
            this.at = at;
            this.kind = kind;
            this.inView = inView;
        }
    }

    private @Nullable RoadRoute seen;
    private boolean told;
    private long toldAt;
    private final List<Said> said = new ArrayList<>();
    private boolean arrived;

    /** What to say this tick, or null. */
    public @Nullable Cue next(long nowMillis, DrivePolicy policy, DriveReadout readout) {
        RoadRoute route = policy.route();
        if (route != null && route != seen) {
            seen = route;
            arrived = false;
            boolean first = !told;
            if (first || nowMillis - toldAt >= ROUTE_GAP_MILLIS) {
                told = true;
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

    private @Nullable Cue coming(long nowMillis, RoadRoute route, DriveReadout readout) {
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
        List<Turn> turns = route.turns();
        int after = turns.indexOf(turn) + 1;
        Turn then = after < turns.size() && turns.get(after).at() - turn.until() <= THEN ? turns.get(after) : null;
        return new Cue.Coming(turn, readout.distance(), then);
    }
}
