package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The way by road to a destination, from part-way along its first road to part-way along its last. */
public final class RoadRoute {
    /** One road of the route, and where on the route it starts and ends. */
    public record Stretch(DirectedRoad road, double from, double to) {
    }

    private static final double LOOK_BEHIND = 16;
    private static final double LOOK_AHEAD = 96;
    private static final double MAX_LANE_OFFSET = 4;

    private final List<Stretch> stretches;
    private final Line line;
    private final double walk;
    private final List<Turn> turns;

    /** @param walk the distance on foot from the end of the route */
    public RoadRoute(RoadNetwork network, List<DirectedRoad> roads, double startAlong, double endAlong, double walk) {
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
    }

    public List<Stretch> stretches() {
        return stretches;
    }

    public Line line() {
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

    /** The nearest point of the route to a player last seen at {@code along}, without jumping to a later part nearby. */
    public Line.Near nearest(double along, double x, double z) {
        return line.nearest(x, z, along - LOOK_BEHIND, along + LOOK_AHEAD);
    }

    public double widthAt(double along) {
        return roadAt(along).width();
    }

    /** The middle of the lane to drive in: the right-hand side of a two-way road. */
    public Point lanePoint(double along) {
        Point centre = line.at(along);
        Road road = roadAt(along);
        Point heading = line.heading(along - 1, along + 1);
        double length = Math.hypot(heading.x(), heading.z());
        if (road.oneway() || length == 0) {
            return centre;
        }
        double offset = Math.min(MAX_LANE_OFFSET, road.width() / 4) / length;
        return new Point(centre.x() - heading.z() * offset, centre.y(), centre.z() + heading.x() * offset);
    }

    public List<Turn> turns() {
        return turns;
    }

    /** The turn ahead, or the one being made. */
    public @Nullable Turn nextTurn(double along) {
        for (Turn turn : turns) {
            if (turn.until() > along) {
                return turn;
            }
        }
        return null;
    }

    private Road roadAt(double along) {
        for (Stretch stretch : stretches) {
            if (along < stretch.to()) {
                return stretch.road().road();
            }
        }
        return stretches.getLast().road().road();
    }
}
