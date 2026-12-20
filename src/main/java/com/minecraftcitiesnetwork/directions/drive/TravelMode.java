package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/** How a player is travelling, which decides the guidance they get. */
public enum TravelMode {
    ON_FOOT, DRIVING, OTHER;

    public static @NotNull TravelMode of(boolean inVehicle, boolean inLandVehicle) {
        if (!inVehicle) {
            return ON_FOOT;
        }
        return inLandVehicle ? DRIVING : OTHER;
    }
}
