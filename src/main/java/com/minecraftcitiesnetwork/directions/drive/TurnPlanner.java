package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Works out the instructions for a route. Junctions close together make one instruction, because drivers
 * take an offset crossing or a split junction as one.
 */
final class TurnPlanner {
    private static final double MEASURE = 12;
    private static final double MERGE = 15;
    private static final double STRAIGHT = 25;
    private static final double BEAR = 60;
    private static final double TURN = 150;
    private static final double FORK = 35;

    private final RoadNetwork network;
    private final List<RoadRoute.Stretch> stretches;
    private final Line line;
    private final List<Turn> turns = new ArrayList<>();

    private TurnPlanner(@NotNull RoadNetwork network, @NotNull List<RoadRoute.Stretch> stretches, @NotNull Line line) {
        this.network = network;
        this.stretches = stretches;
        this.line = line;
    }

    static @NotNull List<Turn> plan(@NotNull RoadNetwork network, @NotNull List<RoadRoute.Stretch> stretches,
            @NotNull Line line) {
        TurnPlanner planner = new TurnPlanner(network, stretches, line);
        planner.run();
        return List.copyOf(planner.turns);
    }

    /** Junction i joins stretch i to stretch i + 1. */
    private void run() {
        int last = stretches.size() - 2;
        int i = 0;
        if (roundabout(0)) {
            i = leaveRoundabout(0, 0);
        }
        while (i <= last) {
            if (roundabout(i + 1)) {
                i = leaveRoundabout(stretches.get(i).to(), i + 1);
            } else if (turnsBack(i)) {
                turns.add(new Turn(stretches.get(i).to(), stretches.get(i).to(), TurnKind.U_TURN, 0));
                i++;
            } else if (otherWays(i).isEmpty()) {
                i++;
            } else {
                int end = i;
                while (end < last && !roundabout(end + 2) && !turnsBack(end + 1) && !otherWays(end + 1).isEmpty()
                        && stretches.get(end + 1).to() - stretches.get(end).to() < MERGE) {
                    end++;
                }
                addTurn(i, end);
                i = end + 1;
            }
        }
    }

    /** Adds "take exit N" for the ring whose first stretch is {@code first}; returns the next junction to look at. */
    private int leaveRoundabout(double at, int first) {
        int exits = 0;
        for (int i = first; i < stretches.size() - 1; i++) {
            DirectedRoad next = stretches.get(i + 1).road();
            DirectedRoad arrived = stretches.get(i).road();
            Point in = arrived.line().heading(arrived.length() - MEASURE, arrived.length());
            List<DirectedRoad> leaving = network.leaving(arrived.end()).stream()
                    .filter(r -> !r.road().roundabout())
                    .sorted(Comparator.comparingDouble(r -> -Angles.between(in, r.line().heading(0, MEASURE))))
                    .toList();
            if (!next.road().roundabout()) {
                turns.add(new Turn(at, stretches.get(i).to(), TurnKind.ROUNDABOUT, exits + leaving.indexOf(next) + 1));
                return i + 1;
            }
            exits += leaving.size();
        }
        return stretches.size();                                  // the route ends on the roundabout
    }

    private void addTurn(int first, int last) {
        double at = stretches.get(first).to();
        double until = stretches.get(last).to();
        Point in = line.heading(at - MEASURE, at);
        double angle = Angles.between(in, line.heading(until, until + MEASURE));
        TurnKind kind = kind(angle);
        if (kind == null) {
            double nearest = Double.NaN;
            for (int i = first; i <= last; i++) {
                for (DirectedRoad other : otherWays(i)) {
                    double a = Angles.between(in, other.line().heading(0, MEASURE));
                    if (Math.abs(a) <= FORK && !(Math.abs(a - angle) >= Math.abs(nearest - angle))) {
                        nearest = a;
                    }
                }
            }
            if (Double.isNaN(nearest)) {
                return;
            }
            kind = angle < nearest ? TurnKind.KEEP_LEFT : TurnKind.KEEP_RIGHT;
        }
        turns.add(new Turn(at, until, kind, 0));
    }

    private static @Nullable TurnKind kind(double angle) {
        double size = Math.abs(angle);
        boolean right = angle > 0;
        if (size > TURN) {
            return TurnKind.U_TURN;
        }
        if (size >= BEAR) {
            return right ? TurnKind.TURN_RIGHT : TurnKind.TURN_LEFT;
        }
        if (size >= STRAIGHT) {
            return right ? TurnKind.BEAR_RIGHT : TurnKind.BEAR_LEFT;
        }
        return null;
    }

    private @NotNull List<DirectedRoad> otherWays(int junction) {
        DirectedRoad arrived = stretches.get(junction).road();
        DirectedRoad next = stretches.get(junction + 1).road();
        return network.leaving(arrived.end()).stream()
                .filter(r -> r != next && r != network.reverse(arrived)).toList();
    }

    private boolean turnsBack(int junction) {
        return stretches.get(junction + 1).road() == network.reverse(stretches.get(junction).road());
    }

    private boolean roundabout(int stretch) {
        return stretches.get(stretch).road().road().roundabout();
    }
}
