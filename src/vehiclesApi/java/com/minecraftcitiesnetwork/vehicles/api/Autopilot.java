package com.minecraftcitiesnetwork.vehicles.api;

import org.jetbrains.annotations.NotNull;

/**
 * Only what Directions calls, declared by hand to compile against. The Vehicles plugin has the real type; this
 * copy is never shipped, and goes once Vehicles publishes its API.
 */
public interface Autopilot {
    record Controls(double throttle, double steer) {
    }

    enum End { DRIVER_INPUT, DRIVER_LEFT, NO_ENGINE, RELEASED, FAILED }

    @NotNull Controls controls();

    void ended(@NotNull End reason);
}
