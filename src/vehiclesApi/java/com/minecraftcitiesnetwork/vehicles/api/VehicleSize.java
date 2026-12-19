package com.minecraftcitiesnetwork.vehicles.api;

/**
 * Only what Directions calls, declared by hand to compile against. The Vehicles plugin has the real type; this
 * copy is never shipped, and goes once Vehicles publishes its API.
 */
public record VehicleSize(double ahead, double behind, double halfWidth) {
}
