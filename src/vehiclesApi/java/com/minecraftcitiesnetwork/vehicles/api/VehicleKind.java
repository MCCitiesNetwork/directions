package com.minecraftcitiesnetwork.vehicles.api;

import org.jetbrains.annotations.NotNull;

/**
 * Only what Directions calls, declared by hand to compile against. The Vehicles plugin has the real type; this
 * copy is never shipped, and goes once Vehicles publishes its API.
 */
public interface VehicleKind {
    @NotNull VehicleTerrain terrain();
}
