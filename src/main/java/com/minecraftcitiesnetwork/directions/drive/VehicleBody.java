package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/** A whole vehicle among the blocks: whether it fits at a place, facing one way, and how high it stands there. */
final class VehicleBody {
    /** What a vehicle climbs. */
    static final double STEP = 1.01;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    /** No block fits between two points of its edge. */
    private static final double APART = 0.5;
    /** Blocks above the floor that a vehicle fills, and below it that it can come down. */
    private static final int HEADROOM = 2;
    private static final int DROP = 2;
    /** A vehicle's height, about: a lorry is taller, but so are its roads. */
    private static final double HEIGHT = 1.45;
    /** Each lifts it onto a step, from where it may meet another. */
    private static final int LIFTS = 3;

    private final RoadBlocks blocks;
    /** The points of its edge, ahead of its position and right of it. */
    private final double[] aheads;
    private final double[] rights;

    /** @param margin kept free all round it */
    VehicleBody(@NotNull RoadBlocks blocks, @NotNull AutopilotVehicle vehicle, double margin) {
        this.blocks = blocks;
        double ahead = vehicle.ahead() + margin;
        double behind = vehicle.behind() + margin;
        double half = vehicle.halfWidth() + margin;
        int along = Math.max(1, (int) Math.ceil((ahead + behind) / APART));
        int across = Math.max(1, (int) Math.ceil(2 * half / APART));
        this.aheads = new double[2 * (along + across)];
        this.rights = new double[aheads.length];
        int n = 0;
        for (int i = 0; i < along; i++) {
            double far = (ahead + behind) * i / along;
            aheads[n] = far - behind;
            rights[n++] = -half;
            aheads[n] = ahead - far;
            rights[n++] = half;
        }
        for (int i = 0; i < across; i++) {
            double far = 2 * half * i / across;
            aheads[n] = ahead;
            rights[n++] = far - half;
            aheads[n] = -behind;
            rights[n++] = half - far;
        }
    }

    /**
     * How high it stands there, or NaN when it does not fit or nothing holds it up.
     *
     * @param hx   the way it faces, with {@code hz} 1 long
     * @param from how high it stood just before
     */
    double stand(double x, double z, double hx, double hz, double from) {
        double floor = from;
        for (int lift = 0; lift < LIFTS; lift++) {
            double highest = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < aheads.length; i++) {
                double top = top(x + hx * aheads[i] - hz * rights[i], z + hz * aheads[i] + hx * rights[i], floor);
                if (top == Double.POSITIVE_INFINITY) {
                    return Double.NaN;
                }
                highest = Math.max(highest, top);
            }
            if (highest == Double.NEGATIVE_INFINITY) {
                return Double.NaN;
            }
            if (highest <= floor) {
                return highest;
            }
            floor = highest;
        }
        return floor;
    }

    /**
     * How high a block is to a vehicle standing at {@code from}: infinite for what is more than a step up, and for a
     * fence or a wall, although from a slab or a kerb its top is no more than that.
     */
    static double topOf(@NotNull RoadBlocks blocks, int x, int y, int z, double height, double from) {
        double top = y + height;
        boolean climbs = top <= from || (top <= from + STEP && (height <= 1 || isSunk(blocks, x, y, z)));
        return climbs ? top : Double.POSITIVE_INFINITY;
    }

    /** Whether a wall is set into the road, so that only the top of it sticks out: then there is road beside it. */
    private static boolean isSunk(@NotNull RoadBlocks blocks, int x, int y, int z) {
        int beside = 0;
        for (int[] side : SIDES) {
            if (blocks.height(x + side[0], y, z + side[1]) == 1) {
                beside++;
            }
        }
        return beside >= 2;
    }

    /** How high the ground is there, infinite for what is too high to climb, or minus infinity for a drop. */
    private double top(double x, double z, double from) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int feet = (int) Math.floor(from + 1e-3);
        for (int y = feet + HEADROOM; y >= feet - DROP; y--) {
            if (y >= from + HEIGHT) {
                continue;
            }
            double height = blocks.height(bx, y, bz);
            if (Double.isNaN(height)) {
                return from;
            }
            if (height > 0) {
                return topOf(blocks, bx, y, bz, height, from);
            }
        }
        return Double.NEGATIVE_INFINITY;
    }
}
