package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/** Which side of a player something is on. */
public enum Bearing {
    AHEAD, RIGHT, BEHIND, LEFT;

    public static @NotNull Bearing of(@NotNull Point facing, @NotNull Point from, @NotNull Point to) {
        double angle = Angles.between(facing, new Point(to.x() - from.x(), 0, to.z() - from.z()));
        if (Math.abs(angle) <= 45) {
            return AHEAD;
        }
        if (Math.abs(angle) >= 135) {
            return BEHIND;
        }
        return angle > 0 ? RIGHT : LEFT;
    }
}
