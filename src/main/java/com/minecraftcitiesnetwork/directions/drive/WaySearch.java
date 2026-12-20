package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds a way for a whole vehicle past what stands on a road, where moving the lane sideways is not enough: over places
 * and headings, each tried with all of the vehicle. It only drives forwards, in bends the vehicle can follow.
 */
final class WaySearch {
    /** Between two places on the way. */
    static final double MOVE = 0.5;
    /** The headings, and so the tightest bend: one further each {@link #MOVE}. */
    private static final int HEADINGS = 24;
    private static final double TURN = 2 * Math.PI / HEADINGS;
    /** Further than this from the line it was to drive, it is somewhere else. */
    static final double ASIDE = 7;
    /** Looked at before giving up: a few tenths of a second. */
    private static final int MOST = 60_000;
    /** Places on the line looked at for the one beside the vehicle, from the one it was at last. */
    private static final int BACK = 2;
    private static final int ON = 4;
    private static final double OUT_COST = 0.15;
    private static final double TURN_COST = 0.15;
    private static final double TIGHT_COST = 0.6;
    /** For each block up, as onto a pavement. */
    private static final double CLIMB_COST = 2;
    /** Further than this off the line's own heading, it has not come past yet. */
    private static final double STRAIGHT = Math.cos(Math.toRadians(35));
    /** Further than this above or below the road, it is on another one. The map is up to a block out. */
    private static final double LEVEL = 2.5;
    /** Further than this above the road, it is climbing over something. */
    static final double ABOVE = 1.6;
    /** Kept free beside the vehicle: what it must have, and what it likes to have. */
    private static final double[] MARGINS = {0.25, 0.1, 0};
    private static final double ROOM = 0.4;

    /** @param spare kept free all round the vehicle, all along the way */
    record Way(@NotNull List<Point> points, double spare) {
        /** Whether it has all the room looked for. */
        boolean isRoomy() {
            return spare >= MARGINS[0];
        }
    }

    private record Node(double guess, double cost, long key, double x, double z, int heading, double floor, int beside,
            @Nullable Node from) implements Comparable<Node> {
        @Override
        public int compareTo(Node other) {
            return Double.compare(guess, other.guess);
        }
    }

    private final RoadBlocks blocks;
    private final AutopilotVehicle vehicle;

    WaySearch(@NotNull RoadBlocks blocks, @NotNull AutopilotVehicle vehicle) {
        this.blocks = blocks;
        this.vehicle = vehicle;
    }

    /**
     * The way from there to beside the end of the line, at the height the vehicle stands at, or null when there is none.
     *
     * @param start  where the vehicle is, at the height it stands at
     * @param facing the way it faces
     * @param line   the line it was to drive, a point about every block, at the height of the road
     */
    @Nullable Way find(@NotNull Point start, @NotNull Point facing, @NotNull List<Point> line) {
        for (double margin : MARGINS) {
            List<Point> way = find(start, facing, line, margin);
            if (way != null) {
                return new Way(way, margin);
            }
        }
        return null;
    }

    private @Nullable List<Point> find(@NotNull Point start, @NotNull Point facing, @NotNull List<Point> line, double margin) {
        VehicleBody body = new VehicleBody(blocks, vehicle, margin);
        VehicleBody roomy = new VehicleBody(blocks, vehicle, ROOM);
        double ahead = Math.atan2(facing.z(), facing.x());
        int last = line.size() - 1;
        PriorityQueue<Node> open = new PriorityQueue<>();
        Map<Long, Double> best = new HashMap<>();
        open.add(new Node(0, 0, key(start.x(), start.z(), 0), start.x(), start.z(), 0, start.y(), 0, null));
        for (int looked = 0; looked < MOST && !open.isEmpty(); looked++) {
            Node at = open.poll();
            if (at.cost > best.getOrDefault(at.key, Double.POSITIVE_INFINITY)) {
                continue;
            }
            if (at.beside == last && Math.abs(at.floor - line.getLast().y()) <= LEVEL
                    && isStraight(line, ahead + at.heading * TURN)) {
                return smooth(points(at), body);
            }
            for (int turn = -1; turn <= 1; turn++) {
                int heading = Math.floorMod(at.heading + turn, HEADINGS);
                double hx = Math.cos(ahead + heading * TURN);
                double hz = Math.sin(ahead + heading * TURN);
                double x = at.x + hx * MOVE;
                double z = at.z + hz * MOVE;
                int beside = beside(line, at.beside, x, z);
                double out = line.get(beside).distanceTo(x, z);
                double floor = out > ASIDE ? Double.NaN : body.stand(x, z, hx, hz, at.floor);
                if (Double.isNaN(floor) || (floor > at.floor && floor > line.get(beside).y() + ABOVE)) {
                    continue;
                }
                double cost = at.cost + MOVE * (1 + OUT_COST * out) + TURN_COST * Math.abs(turn)
                        + CLIMB_COST * Math.max(0, floor - at.floor);
                long key = key(x, z, heading);
                if (cost >= best.getOrDefault(key, Double.POSITIVE_INFINITY)) {
                    continue;
                }
                if (Double.isNaN(roomy.stand(x, z, hx, hz, at.floor))) {
                    cost += TIGHT_COST * MOVE;
                    if (cost >= best.getOrDefault(key, Double.POSITIVE_INFINITY)) {
                        continue;
                    }
                }
                best.put(key, cost);
                open.add(new Node(cost + last - beside, cost, key, x, z, heading, floor, beside, at));
            }
        }
        return null;
    }

    private static boolean isStraight(@NotNull List<Point> line, double heading) {
        Point a = line.get(Math.max(0, line.size() - 1 - ON));
        Point b = line.getLast();
        double length = a.distanceTo(b.x(), b.z());
        return length == 0
                || (Math.cos(heading) * (b.x() - a.x()) + Math.sin(heading) * (b.z() - a.z())) / length >= STRAIGHT;
    }

    private static int beside(@NotNull List<Point> line, int from, double x, double z) {
        int nearest = from;
        double least = Double.POSITIVE_INFINITY;
        for (int i = Math.max(0, from - BACK); i <= Math.min(line.size() - 1, from + ON); i++) {
            double distance = line.get(i).distanceTo(x, z);
            if (distance < least) {
                least = distance;
                nearest = i;
            }
        }
        return nearest;
    }

    private static long key(double x, double z, int heading) {
        return (Math.round(x / MOVE) & 0x1FFFFFFL) << 30 | (Math.round(z / MOVE) & 0x1FFFFFFL) << 5 | heading;
    }

    private static @NotNull List<Point> points(@NotNull Node end) {
        List<Point> points = new ArrayList<>();
        for (Node node = end; node != null; node = node.from) {
            points.add(new Point(node.x, node.floor, node.z));
        }
        return points.reversed();
    }

    /** Each point averaged with those beside it, if the vehicle still fits all along. */
    private static @NotNull List<Point> smooth(@NotNull List<Point> way, @NotNull VehicleBody body) {
        List<Point> smooth = new ArrayList<>(way);
        for (int i = 1; i < way.size() - 1; i++) {
            int reach = Math.min(2, Math.min(i, way.size() - 1 - i));
            double x = 0;
            double z = 0;
            for (int j = i - reach; j <= i + reach; j++) {
                x += way.get(j).x();
                z += way.get(j).z();
            }
            smooth.set(i, new Point(x / (2 * reach + 1), way.get(i).y(), z / (2 * reach + 1)));
        }
        double floor = way.getFirst().y();
        for (int i = 1; i < smooth.size(); i++) {
            Point a = smooth.get(i - 1);
            Point b = smooth.get(Math.min(smooth.size() - 1, i + 1));
            double length = a.distanceTo(b.x(), b.z());
            Point p = smooth.get(i);
            floor = length == 0 ? floor
                    : body.stand(p.x(), p.z(), (b.x() - a.x()) / length, (b.z() - a.z()) / length, floor);
            if (Double.isNaN(floor)) {
                return way;
            }
        }
        return smooth;
    }
}
