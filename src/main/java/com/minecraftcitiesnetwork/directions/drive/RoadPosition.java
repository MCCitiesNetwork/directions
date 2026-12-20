package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/** A point on a road: how far along it is in the direction driven, and how far from the place asked about. */
public record RoadPosition(@NotNull DirectedRoad road, double along, double offset, @NotNull Point point) {
}
