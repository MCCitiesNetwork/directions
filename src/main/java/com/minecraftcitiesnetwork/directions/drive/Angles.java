package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/** Horizontal angles, with x east and z south. */
public final class Angles {
    private Angles() {
    }

    /** Degrees from direction a to direction b, -180 to 180, positive to the right. */
    public static double between(double ax, double az, double bx, double bz) {
        return Math.toDegrees(Math.atan2(ax * bz - az * bx, ax * bx + az * bz));
    }

    static double between(@NotNull Point a, @NotNull Point b) {
        return between(a.x(), a.z(), b.x(), b.z());
    }
}
