package com.minecraftcitiesnetwork.directions.drive;

import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** A copy of the blocks about a stretch of road, to search on another thread. What was not copied is a wall. */
final class BlockPatch implements RoadBlocks {
    private static final int BELOW = 4;
    private static final int ABOVE = 5;

    private final int west;
    private final int north;
    private final int bottom;
    private final int width;
    private final int depth;
    private final int tall;
    private final float[] heights;

    /** @param around at the height of the road, and {@code reach} blocks to each side of them are copied */
    BlockPatch(@NotNull RoadBlocks blocks, @NotNull List<Point> around, int reach) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (Point p : around) {
            minX = Math.min(minX, p.x());
            minY = Math.min(minY, p.y());
            minZ = Math.min(minZ, p.z());
            maxX = Math.max(maxX, p.x());
            maxY = Math.max(maxY, p.y());
            maxZ = Math.max(maxZ, p.z());
        }
        this.west = (int) Math.floor(minX) - reach;
        this.north = (int) Math.floor(minZ) - reach;
        this.bottom = (int) Math.floor(minY) - BELOW;
        this.width = (int) Math.floor(maxX) + reach + 1 - west;
        this.depth = (int) Math.floor(maxZ) + reach + 1 - north;
        this.tall = (int) Math.floor(maxY) + ABOVE - bottom;
        this.heights = new float[width * depth * tall];
        Arrays.fill(heights, Float.POSITIVE_INFINITY);
        boolean[] copied = new boolean[width * depth];
        for (Point p : around) {
            int px = (int) Math.floor(p.x()) - west;
            int pz = (int) Math.floor(p.z()) - north;
            for (int x = px - reach; x <= px + reach; x++) {
                for (int z = pz - reach; z <= pz + reach; z++) {
                    if (copied[x * depth + z] || (x - px) * (x - px) + (z - pz) * (z - pz) > reach * reach) {
                        continue;
                    }
                    copied[x * depth + z] = true;
                    for (int y = 0; y < tall; y++) {
                        heights[(x * depth + z) * tall + y] = (float) blocks.height(x + west, y + bottom, z + north);
                    }
                }
            }
        }
    }

    @Override
    public double height(int x, int y, int z) {
        int i = x - west;
        int j = y - bottom;
        int k = z - north;
        return i < 0 || j < 0 || k < 0 || i >= width || j >= tall || k >= depth ? Double.POSITIVE_INFINITY
                : heights[(i * depth + k) * tall + j];
    }
}
