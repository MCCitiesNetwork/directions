package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/**
 * A place to leave the road for a destination.
 *
 * @param along how far along the road it is, in the road's own direction
 * @param walk  the distance on foot from there
 */
public record RoadEnd(@NotNull Road road, double along, double walk) {
}
