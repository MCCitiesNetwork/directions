package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/** Remembers the blocks read during one look, which asks for most of them many times over. */
final class SeenBlocks implements RoadBlocks {
    private final RoadBlocks world;
    private long[] keys = new long[1 << 13];
    private double[] heights = new double[keys.length];
    private int size;

    SeenBlocks(@NotNull RoadBlocks world) {
        this.world = world;
        forget();
    }

    void forget() {
        Arrays.fill(keys, Long.MIN_VALUE);
        size = 0;
    }

    @Override
    public double height(int x, int y, int z) {
        long key = (x & 0x3FFFFFFL) << 36 | (z & 0x3FFFFFFL) << 10 | (y & 0x3FFL);
        int at = place(keys, key);
        if (keys[at] != key) {
            if (2 * size >= keys.length) {
                grow();
                at = place(keys, key);
            }
            keys[at] = key;
            heights[at] = world.height(x, y, z);
            size++;
        }
        return heights[at];
    }

    private static int place(long @NotNull [] keys, long key) {
        int at = (int) ((key * 0x9E3779B97F4A7C15L) >>> 40) & (keys.length - 1);
        while (keys[at] != key && keys[at] != Long.MIN_VALUE) {
            at = (at + 1) & (keys.length - 1);
        }
        return at;
    }

    private void grow() {
        long[] oldKeys = keys;
        double[] oldHeights = heights;
        keys = new long[2 * oldKeys.length];
        heights = new double[keys.length];
        Arrays.fill(keys, Long.MIN_VALUE);
        for (int i = 0; i < oldKeys.length; i++) {
            if (oldKeys[i] != Long.MIN_VALUE) {
                int at = place(keys, oldKeys[i]);
                keys[at] = oldKeys[i];
                heights[at] = oldHeights[i];
            }
        }
    }
}
