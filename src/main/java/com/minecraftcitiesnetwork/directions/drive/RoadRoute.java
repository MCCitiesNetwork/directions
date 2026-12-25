package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The way by road to a destination, from part-way along its first road to part-way along its last. */
public final class RoadRoute {
    /** One road of the route, and where on the route it starts and ends. */
    public record Stretch(@NotNull DirectedRoad road, double from, double to) {
    }

    private static final double LOOK_BEHIND = 16;
    private static final double LOOK_AHEAD = 96;
    private static final double MAX_LANE_OFFSET = 4;
    /** Kept free between a vehicle and the edge of the road, as long as it stays this far on its own side of the middle. */
    private static final double EDGE_ROOM = 2;
    private static final double MIDDLE_ROOM = 0.3;
    /** How much of a move must be along a road to count as driving that way: not a swing across it. */
    private static final double ALONG_ROAD = 0.5;
    /** How much further off than the other leg of a dead end one may be, and still be where the player is. */
    private static final double SAME_ROAD = 0.5;

    private final List<Stretch> stretches;
    private final Line line;
    private final double walk;
    private final List<Turn> turns;
    /** Where it goes back the way it came. */
    private final List<Double> turnsBack;

    /** @param walk the distance on foot from the end of the route */
    public RoadRoute(@NotNull RoadNetwork network, @NotNull List<DirectedRoad> roads, double startAlong,
            double endAlong, double walk) {
        List<Stretch> parts = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        double at = 0;
        for (int i = 0; i < roads.size(); i++) {
            DirectedRoad road = roads.get(i);
            Line part = road.line().part(i == 0 ? startAlong : 0, i == roads.size() - 1 ? endAlong : road.length());
            parts.add(new Stretch(road, at, at + part.length()));
            lines.add(part);
            at += part.length();
        }
        this.stretches = List.copyOf(parts);
        this.line = Line.join(lines);
        this.walk = walk;
        this.turns = TurnPlanner.plan(network, stretches, line);
        List<Double> back = new ArrayList<>();
        for (int i = 1; i < roads.size(); i++) {
            if (roads.get(i) == network.reverse(roads.get(i - 1))) {
                back.add(stretches.get(i).from());
            }
        }
        this.turnsBack = List.copyOf(back);
    }

    public @NotNull List<Stretch> stretches() {
        return stretches;
    }

    public @NotNull Line line() {
        return line;
    }

    public double length() {
        return line.length();
    }

    public double walk() {
        return walk;
    }

    /** The distance left by road. */
    public double remaining(double along) {
        return length() - along;
    }

    /**
     * The nearest point of the route to a player last seen at {@code along}, without jumping to a later part nearby.
     * Where the route goes back along the same road, only the way they drive tells which of the two they are on.
     *
     * @param heading which way they are moving, or null when they are not, which leaves them on the part they were on
     */
    public Line.@NotNull Near nearest(double along, double x, double z, @Nullable Point heading) {
        Double back = turnBackBy(along);
        if (back == null) {
            return line.nearest(x, z, along - LOOK_BEHIND, along + LOOK_AHEAD);
        }
        double mirrored = 2 * back - along;
        Line.Near out = line.nearest(x, z, Math.min(along, mirrored) - LOOK_BEHIND, back);
        Line.Near home = line.nearest(x, z, back, Math.max(along, mirrored) + LOOK_AHEAD);
        boolean isOut = along <= back;
        Line.Near same = isOut ? out : home;
        Line.Near other = isOut ? home : out;
        return heading != null && other.distance() <= same.distance() + SAME_ROAD
                && goes(heading, isOut ? line.heading(home.along(), home.along() + 2) : line.heading(out.along() - 2, out.along()))
                ? other : same;
    }

    /** Whether the route goes back the way it came between these two places on it. */
    boolean turnsBackBetween(double a, double b) {
        return turnsBack.stream().anyMatch(back -> Math.min(a, b) <= back && back < Math.max(a, b));
    }

    /** The first place from there on where it goes back the way it came, or null. */
    @Nullable Double turnBackFrom(double along) {
        return turnsBack.stream().filter(back -> back >= along).findFirst().orElse(null);
    }

    private @Nullable Double turnBackBy(double along) {
        return turnsBack.stream().filter(back -> Math.abs(back - along) <= LOOK_AHEAD)
                .min(Comparator.comparingDouble(back -> Math.abs(back - along))).orElse(null);
    }

    private static boolean goes(@NotNull Point heading, @NotNull Point way) {
        return heading.x() * way.x() + heading.z() * way.z()
                > ALONG_ROAD * Math.hypot(heading.x(), heading.z()) * Math.hypot(way.x(), way.z());
    }

    public double widthAt(double along) {
        return roadAt(along).road().width();
    }

    /** The middle of the lane to drive in: the right-hand side of a two-way road. */
    public @NotNull Point lanePoint(double along) {
        return lanePoint(along, Double.POSITIVE_INFINITY);
    }

    /**
     * Where to drive in the lane: where the road file says it runs, or else its middle, or nearer the middle of the
     * road where that leaves a vehicle too little room at the edge.
     *
     * @param halfWidth of the vehicle, or infinity for the middle of the lane
     */
    @NotNull Point lanePoint(double along, double halfWidth) {
        Point centre = line.at(along);
        DirectedRoad directed = roadAt(along);
        Road road = directed.road();
        Point heading = line.heading(along - 1, along + 1);
        double length = Math.hypot(heading.x(), heading.z());
        Road.Lanes lanes = road.lanes();
        if (length == 0 || (road.oneway() && lanes == null)) {
            return centre;
        }
        double offset;
        if (lanes != null) {
            offset = (directed.forward() ? lanes.forward() : lanes.backward()) / length;
        } else {
            double clear = Math.max(road.width() / 2 - halfWidth - EDGE_ROOM, halfWidth + MIDDLE_ROOM);
            offset = Math.min(Math.min(MAX_LANE_OFFSET, road.width() / 4), clear) / length;
        }
        return new Point(centre.x() - heading.z() * offset, centre.y(), centre.z() + heading.x() * offset);
    }

    public @NotNull List<Turn> turns() {
        return turns;
    }

    /** The turn ahead, or the one being made. */
    public @Nullable Turn nextTurn(double along) {
        for (Turn turn : turns) {
            // At the tip of a dead end, the turn is still to be made.
            if (turn.until() > along || (turn.until() == along && turnsBack.contains(along))) {
                return turn;
            }
        }
        return null;
    }

    private @NotNull DirectedRoad roadAt(double along) {
        for (Stretch stretch : stretches) {
            if (along < stretch.to()) {
                return stretch.road();
            }
        }
        return stretches.getLast().road();
    }
}
