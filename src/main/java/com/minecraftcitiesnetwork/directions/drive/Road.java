package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A stretch of road between two junctions.
 *
 * @param oneway  can only be driven from {@code from} to {@code to}
 * @param guessed the join could not be confirmed when the road was traced
 * @param closed  no car gets through, for bollards or a wall
 * @param lanes   where each way's lane runs, found in the blocks; null to work it out from the width
 * @param line    the centre of the road, from {@code from} to {@code to}; y is its top block
 */
public record Road(int id, int from, int to, boolean oneway, double width, boolean highway, boolean roundabout,
                   boolean guessed, boolean closed, @Nullable Lanes lanes, @NotNull Line line) {

    /**
     * How far right of the line each way's lane runs: the middle of its own carriageway, where a divider stands
     * down the road.
     *
     * @param forward  driving from {@code from} to {@code to}
     * @param backward driving the other way, right of the line as that way sees it
     */
    public record Lanes(double forward, double backward) {
    }
}
