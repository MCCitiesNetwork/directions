package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/**
 * A stretch of road between two junctions.
 *
 * @param oneway  can only be driven from {@code from} to {@code to}
 * @param guessed the join could not be confirmed when the road was traced
 * @param closed  no car gets through, for bollards or a wall
 * @param line    the centre of the road, from {@code from} to {@code to}; y is its top block
 */
public record Road(int id, int from, int to, boolean oneway, double width, boolean highway, boolean roundabout,
                   boolean guessed, boolean closed, @NotNull Line line) {
}
