package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.List;

/**
 * Moves a lane sideways round walls, fences and posts: the road map knows where a road runs, not what stands on it.
 * Finds the way that costs least, where a wall costs most, then a tight squeeze, then being out of the lane.
 */
final class LaneFitter {
    /**
     * @param offsets how far right of the lane to drive at each point
     * @param floors  how high the vehicle stands at each point
     * @param tight   where something stands close beside the vehicle
     * @param wall    the first point it cannot get past, or -1
     */
    record Fit(double @NotNull [] offsets, double @NotNull [] floors, boolean @NotNull [] tight, int wall) {
    }

    /** Between two places beside each other, across the road. */
    private static final double SIDE = 0.5;
    /** The places to either side of the lane. */
    private static final int MOST = 12;
    private static final int PLACES = 2 * MOST + 1;
    /** Points driven between two moves to the next place. */
    private static final int MOVE_EVERY = 3;
    /** What a vehicle climbs. */
    private static final double STEP = 1.01;
    /** A vehicle's height, about: a lorry is taller, but so are its roads. */
    private static final double HEIGHT = 1.5;
    /** Blocks above the floor that a vehicle fills, and below it that it can come down. */
    private static final int HEADROOM = 2;
    private static final int DROP = 2;
    /** Columns looked at beside the vehicle, each a {@link #SIDE} further out. Kept free where there is room. */
    private static final int ROOM = 2;
    /** Points before and after something that the vehicle keeps clear of it: its own length, and time to straighten. */
    private static final int LENGTH = 4;

    private static final float WALL = 1000;
    /** What it costs to turn beside a wall, for the ends of the vehicle to catch on. */
    private static final float BESIDE = 60;
    private static final float SQUEEZE = 5;
    /** What it costs to drive off the road's own level or with one side on it, and with an edge close beside. */
    private static final float KERB = 2;
    private static final float NEAR_KERB = 0.5F;
    private static final float BY_KERB = 0.1F;
    /** The least that counts as an edge: less than a slab, more than a path beside grass. */
    private static final double EDGE = 0.25;
    /** Places to either side of the lane that show how high the road is. */
    private static final int ABOUT = 2;
    private static final float ASIDE = 0.1F;
    /** Much, since a line that weaves between one edge and the next is hard to follow at speed. */
    private static final float MOVE = 3;

    private final SeenBlocks blocks;
    /** The columns looked at, right of the middle of the vehicle: under it first, then beside it. */
    private final double[] columns;
    private final int under;
    /** The floor the last {@link #cost} ended on, and the lowest block over it that a step up could reach. */
    private double floor;
    private double ceiling;
    /** How high the road is at each point. */
    private double[] road = {};

    LaneFitter(@NotNull RoadBlocks blocks, double halfWidth) {
        this.blocks = new SeenBlocks(blocks);
        // No further apart than a block is wide, so that nothing stands between two.
        int gaps = Math.max(2, (int) Math.ceil(2 * halfWidth / SIDE));
        this.under = gaps + 1;
        this.columns = new double[under + 2 * ROOM];
        for (int i = 0; i < under; i++) {
            columns[i] = -halfWidth + 2 * halfWidth * i / gaps;
        }
        for (int i = 0; i < ROOM; i++) {
            columns[under + 2 * i] = halfWidth + (i + 1) * SIDE;
            columns[under + 2 * i + 1] = -columns[under + 2 * i];
        }
    }

    /**
     * The way along these points.
     *
     * @param offset where it is now, right of the first point
     * @param floor  how high it stands there
     */
    @NotNull Fit fit(@NotNull List<Point> lane, double offset, double floor) {
        blocks.forget();
        int n = lane.size();
        Point[] rights = rights(lane);
        int start = (int) Math.clamp(Math.round(offset / SIDE), -MOST, MOST) + MOST;
        double[][] floors = new double[PLACES][n];
        float[][] costs = new float[PLACES][];
        costs[MOST] = costs(lane, rights, MOST, floors, floor);
        if (start == MOST && isClear(costs[MOST])) {
            return new Fit(new double[n], floors[MOST], new boolean[n], -1);
        }
        road = road(lane, rights, floors[MOST]);
        for (int i = 1; i <= MOST; i++) {
            costs[MOST + i] = costs(lane, rights, MOST + i, floors, floor);
            costs[MOST - i] = costs(lane, rights, MOST - i, floors, floor);
        }
        int[] places = cheapest(costs, start, n);
        double[] offsets = new double[n];
        double[] heights = new double[n];
        boolean[] tight = new boolean[n];
        int wall = -1;
        for (int i = 0; i < n; i++) {
            float here = costs[places[i]][i];
            offsets[i] = (places[i] - MOST) * SIDE;
            heights[i] = floors[places[i]][i];
            tight[i] = here >= SQUEEZE;
            if (wall < 0 && here >= WALL) {
                wall = i;
            }
        }
        return new Fit(offsets, heights, tight, wall);
    }

    /** How high the road is at each point: the lowest ground about the lane, since the map may have it on the kerb. */
    private double @NotNull [] road(@NotNull List<Point> lane, Point @NotNull [] rights, double @NotNull [] floors) {
        double[] road = new double[lane.size()];
        for (int i = 1; i < road.length; i++) {
            double lowest = Double.POSITIVE_INFINITY;
            for (int side = -ABOUT; side <= ABOUT; side++) {
                double top = top(lane.get(i).x() + rights[i].x() * side * SIDE,
                        lane.get(i).z() + rights[i].z() * side * SIDE, floors[i - 1]);
                lowest = top == Double.NEGATIVE_INFINITY ? lowest : Math.min(lowest, top);
            }
            road[i] = lowest == Double.POSITIVE_INFINITY ? floors[i] : lowest;
        }
        return road;
    }

    private static boolean isClear(float @NotNull [] costs) {
        for (float cost : costs) {
            if (cost > 0) {
                return false;
            }
        }
        return true;
    }

    /** The places that cost least altogether, from {@code start}. */
    private static int @NotNull [] cheapest(float @NotNull [][] costs, int start, int n) {
        float[] total = new float[PLACES];
        Arrays.fill(total, Float.POSITIVE_INFINITY);
        total[start] = 0;
        byte[][] from = new byte[n][PLACES];
        for (int i = 1; i < n; i++) {
            float[] next = new float[PLACES];
            for (int place = 0; place < PLACES; place++) {
                int best = place;
                float least = total[place];
                if (i % MOVE_EVERY == 0) {
                    if (place > 0 && total[place - 1] + MOVE < least) {
                        best = place - 1;
                        least = total[best] + MOVE;
                    }
                    if (place < PLACES - 1 && total[place + 1] + MOVE < least) {
                        best = place + 1;
                        least = total[best] + MOVE;
                    }
                }
                from[i][place] = (byte) best;
                next[place] = least + costs[place][i] + ASIDE * Math.abs(place - MOST);
            }
            total = next;
        }
        int place = MOST;
        for (int other = 0; other < PLACES; other++) {
            if (total[other] < total[place]) {
                place = other;
            }
        }
        int[] places = new int[n];
        for (int i = n - 1; i >= 0; i--) {
            places[i] = place;
            place = from[i][place];
        }
        return places;
    }

    /** What each point costs at one place across the road, and the floors there. Places nearer the lane come first. */
    private float @NotNull [] costs(@NotNull List<Point> lane, Point @NotNull [] rights, int place,
            double @NotNull [][] floors, double floor) {
        int n = lane.size();
        float[] costs = new float[n];
        double[] ceilings = new double[n];
        int inner = place == MOST ? place : place < MOST ? place + 1 : place - 1;
        floors[place][0] = floor;
        for (int i = 1; i < n; i++) {
            float here = cost(lane.get(i), rights[i], place - MOST, floors[place][i - 1]);
            if (here >= WALL && inner != place) {
                // Not from behind, but maybe from beside, as past the end of a wall.
                here = Math.min(here, cost(lane.get(i), rights[i], place - MOST, floors[inner][i]));
            }
            floors[place][i] = this.floor;
            ceilings[i] = this.ceiling;
            if (place != MOST && Math.abs(this.floor - road[i]) > EDGE) {
                here = Math.max(here, KERB);
            }
            if (here > 0) {
                spread(costs, i, here);
            }
        }
        for (int i = 1; i < n; i++) {
            if (ceilings[i] < Double.POSITIVE_INFINITY && highest(floors[place], i) + HEIGHT > ceilings[i]) {
                spread(costs, i, WALL);
            }
        }
        return costs;
    }

    private static void spread(float @NotNull [] costs, int i, float cost) {
        for (int j = Math.max(0, i - LENGTH); j <= Math.min(costs.length - 1, i + LENGTH); j++) {
            costs[j] = Math.max(costs[j], j == i ? cost : Math.min(cost, BESIDE));
        }
    }

    /** The highest floor under a vehicle that is partly at that point: one end of it lifts the other. */
    private static double highest(double @NotNull [] floors, int i) {
        double highest = floors[i];
        for (int j = Math.max(1, i - LENGTH - 1); j <= Math.min(floors.length - 1, i + LENGTH + 1); j++) {
            highest = Math.max(highest, floors[j]);
        }
        return highest;
    }

    /** What it costs to be {@code side} places right of a point, come from {@code from}. Leaves {@link #floor}. */
    private float cost(@NotNull Point at, @NotNull Point right, int side, double from) {
        float cost = 0;
        int above = (int) Math.floor(from + 1e-3) + HEADROOM;
        ceiling = Double.POSITIVE_INFINITY;
        double highest = Double.NEGATIVE_INFINITY;
        double lowest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < columns.length; i++) {
            boolean under = i < this.under;
            double offset = side * SIDE + columns[i];
            double x = at.x() + right.x() * offset;
            double z = at.z() + right.z() * offset;
            double top = top(x, z, from);
            if (under && blocks.height((int) Math.floor(x), above, (int) Math.floor(z)) > 0) {
                ceiling = above;
            }
            if (top == Double.POSITIVE_INFINITY) {
                // The closer, the worse.
                cost = Math.max(cost, under ? WALL : SQUEEZE * (ROOM - (i - this.under) / 2));
            } else if (under && top == Double.NEGATIVE_INFINITY) {
                cost = Math.max(cost, SQUEEZE);
            } else if (under) {
                highest = Math.max(highest, top);
                lowest = Math.min(lowest, top);
            } else if (Math.abs(top - highest) > EDGE) {
                // The closer, the worse.
                cost = Math.max(cost, i < this.under + 2 ? NEAR_KERB : BY_KERB);
            }
        }
        if (highest == Double.NEGATIVE_INFINITY) {
            // A wall right across, or a drop.
            floor = from;
            return WALL;
        }
        floor = highest;
        return highest - lowest > EDGE ? Math.max(cost, KERB) : cost;
    }

    /** How high the ground is there: infinite for what is too high to climb, minus infinite for a drop. */
    private double top(double x, double z, double from) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int feet = (int) Math.floor(from + 1e-3);
        for (int y = feet + HEADROOM - 1; y >= feet - DROP; y--) {
            double height = blocks.height(bx, y, bz);
            if (Double.isNaN(height)) {
                return from;
            }
            if (height > 0) {
                double top = y + height;
                return top > from + STEP ? Double.POSITIVE_INFINITY : top;
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    /** A block to the right at each point. */
    static Point @NotNull [] rights(@NotNull List<Point> lane) {
        Point[] rights = new Point[lane.size()];
        for (int i = 0; i < rights.length; i++) {
            Point a = lane.get(Math.max(0, i - 1));
            Point b = lane.get(Math.min(rights.length - 1, i + 1));
            double length = Math.max(1e-6, a.distanceTo(b.x(), b.z()));
            rights[i] = new Point(-(b.z() - a.z()) / length, 0, (b.x() - a.x()) / length);
        }
        return rights;
    }
}
