package com.minecraftcitiesnetwork.directions.drive;

/** A point on a road: how far along it is in the direction driven, and how far from the place asked about. */
public record RoadPosition(DirectedRoad road, double along, double offset, Point point) {
}
