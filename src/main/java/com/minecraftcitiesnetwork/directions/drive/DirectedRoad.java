package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/**
 * A road driven one way.
 *
 * @param index its place in {@link RoadNetwork#directed()}
 * @param line  the road's line in the direction driven
 */
public record DirectedRoad(int index, @NotNull Road road, boolean forward, int start, int end, @NotNull Line line) {
    public double length() {
        return line.length();
    }

    /** Turns a distance along the road itself into one along this direction. */
    double along(double alongRoad) {
        return forward ? alongRoad : length() - alongRoad;
    }
}
