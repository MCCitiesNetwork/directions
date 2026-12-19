package com.minecraftcitiesnetwork.directions.drive;

/** A place in a world, or a direction. */
public record Point(double x, double y, double z) {
    /** Horizontal distance. */
    public double distanceTo(double ox, double oz) {
        return Math.hypot(x - ox, z - oz);
    }
}
