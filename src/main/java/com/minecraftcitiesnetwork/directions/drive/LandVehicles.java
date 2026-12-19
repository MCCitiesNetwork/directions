package com.minecraftcitiesnetwork.directions.drive;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Asks the Vehicles plugin whether a player is in a land vehicle, and stops asking if its version is too old.
 *
 * @param <P> the player
 */
public final class LandVehicles<P> {
    private final Predicate<P> vehicles;
    private final Consumer<String> warn;
    private boolean available = true;

    public LandVehicles(Predicate<P> vehicles, Consumer<String> warn) {
        this.vehicles = vehicles;
        this.warn = warn;
    }

    public boolean carries(P player) {
        if (!available) {
            return false;
        }
        try {
            return vehicles.test(player);
        } catch (LinkageError tooOld) {
            available = false;
            warn.accept("Road guidance needs Vehicles 1.1.0 or newer; it is off until the server restarts.");
            return false;
        }
    }

    public boolean available() {
        return available;
    }
}
