package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.vehicles.api.VehicleRef;
import com.minecraftcitiesnetwork.vehicles.api.VehicleTerrain;
import com.minecraftcitiesnetwork.vehicles.api.VehiclesApi;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.function.Predicate;

/**
 * Whether a player drives or rides in a land vehicle of the Vehicles plugin. The only class that uses its
 * types: load it only when Vehicles is enabled.
 */
public final class VehiclesBridge implements Predicate<Player> {
    @Override
    public boolean test(@NotNull Player player) {
        Entity seat = player.getVehicle();
        VehiclesApi api = Bukkit.getServicesManager().load(VehiclesApi.class);
        if (seat == null || api == null) {
            return false;
        }
        VehicleRef vehicle = api.drivenBy(player);
        if (vehicle == null) {
            vehicle = api.vehicleOf(seat);
        }
        return vehicle != null && vehicle.kind().terrain() == VehicleTerrain.LAND;
    }
}
