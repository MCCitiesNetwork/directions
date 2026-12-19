package com.minecraftcitiesnetwork.vehicles.api;

import java.util.UUID;
import org.bukkit.Location;
import org.jetbrains.annotations.NotNull;

/**
 * Only what Directions calls, declared by hand to compile against. The Vehicles plugin has the real type; this
 * copy is never shipped, and goes once Vehicles publishes its API.
 */
public interface VehicleRef {
    @NotNull UUID id();

    @NotNull VehicleKind kind();

    @NotNull Location location();

    boolean allowsAutopilot();

    double autopilotSpeed();

    double speed();

    float yaw();

    double turnRate();

    double braking();

    @NotNull VehicleSize size();

    boolean engageAutopilot(@NotNull Autopilot autopilot);

    void releaseAutopilot();
}
