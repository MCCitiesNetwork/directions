package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LandVehiclesTest {
    @Test
    void anOldVehiclesIsReportedOnce() {
        List<String> warnings = new ArrayList<>();
        LandVehicles<String> vehicles = new LandVehicles<>(p -> { throw new NoSuchMethodError("terrain"); }, warnings::add);
        assertTrue(vehicles.available());
        assertFalse(vehicles.carries("a"));
        assertFalse(vehicles.carries("b"));
        assertFalse(vehicles.available());
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("1.1.0"), warnings.getFirst());
    }

    @Test
    void theModeFollowsTheVehicle() {
        assertEquals(TravelMode.ON_FOOT, TravelMode.of(false, false));
        assertEquals(TravelMode.DRIVING, TravelMode.of(true, true));
        assertEquals(TravelMode.OTHER, TravelMode.of(true, false));
    }
}
