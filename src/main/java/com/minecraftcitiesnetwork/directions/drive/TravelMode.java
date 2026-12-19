package com.minecraftcitiesnetwork.directions.drive;

/** How a player is travelling, which decides the guidance they get. */
public enum TravelMode {
    ON_FOOT, DRIVING, OTHER;

    public static TravelMode of(boolean inVehicle, boolean inLandVehicle) {
        if (!inVehicle) {
            return ON_FOOT;
        }
        return inLandVehicle ? DRIVING : OTHER;
    }
}
