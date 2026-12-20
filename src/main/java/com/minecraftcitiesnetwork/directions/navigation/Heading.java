package com.minecraftcitiesnetwork.directions.navigation;

import org.jetbrains.annotations.NotNull;

/** The compass points, clockwise from north. */
public enum Heading {
    NORTH, NORTH_EAST, EAST, SOUTH_EAST, SOUTH, SOUTH_WEST, WEST, NORTH_WEST;

    /** The nearest one to a step of {@code dx} east and {@code dz} south. */
    public static @NotNull Heading of(double dx, double dz) {
        double angle = Math.toDegrees(Math.atan2(dx, -dz));
        return values()[Math.floorMod(Math.round(angle / 45.0), values().length)];
    }
}
