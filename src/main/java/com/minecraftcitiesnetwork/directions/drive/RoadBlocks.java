package com.minecraftcitiesnetwork.directions.drive;

/** The blocks a vehicle drives over and into. */
@FunctionalInterface
public interface RoadBlocks {
    /** Nothing anywhere, for driving by the map alone. */
    RoadBlocks UNKNOWN = (x, y, z) -> Double.NaN;

    /** How far what stands in this block reaches above its bottom: 0 for nothing, 1.5 for a fence, NaN when not loaded. */
    double height(int x, int y, int z);
}
