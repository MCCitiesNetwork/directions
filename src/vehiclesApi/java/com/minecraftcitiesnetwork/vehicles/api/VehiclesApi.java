package com.minecraftcitiesnetwork.vehicles.api;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Only what Directions calls, declared by hand to compile against. The Vehicles plugin has the real type; this
 * copy is never shipped, and goes once Vehicles publishes its API.
 */
public interface VehiclesApi {
    @Nullable VehicleRef vehicleOf(@NotNull Entity part);

    @Nullable VehicleRef drivenBy(@NotNull Player player);
}
