package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.Bounds;

/** How far a destination is above or below a player. In blocks, because the floors of a building are not known. */
public final class HeightHint {
    private static final int LEAST = 2;

    private HeightHint() {
    }

    /** Blocks up, negative for down, or 0 when the destination is not wholly above or below. */
    public static int blocks(Bounds destination, double y) {
        int feet = (int) Math.floor(y);
        int up = destination.minY() - feet;
        int down = feet - destination.maxY();
        if (up >= LEAST) {
            return up;
        }
        return down >= LEAST ? -down : 0;
    }
}
