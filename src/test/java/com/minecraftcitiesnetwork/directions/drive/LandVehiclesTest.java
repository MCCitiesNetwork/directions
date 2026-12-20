package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LandVehiclesTest {
    @Test
    void anOldVehiclesIsReportedOnce() {
        List<String> warnings = new ArrayList<>();
        LandVehicles<String> vehicles = new LandVehicles<>(p -> { throw new NoSuchMethodError("terrain"); }, warnings::add);
        Assertions.assertTrue(vehicles.available());
        Assertions.assertFalse(vehicles.carries("a"));
        Assertions.assertFalse(vehicles.carries("b"));
        Assertions.assertFalse(vehicles.available());
        Assertions.assertEquals(1, warnings.size());
        Assertions.assertTrue(warnings.getFirst().contains("1.1.0"), warnings.getFirst());
    }

    @Test
    void theModeFollowsTheVehicle() {
        Assertions.assertEquals(TravelMode.ON_FOOT, TravelMode.of(false, false));
        Assertions.assertEquals(TravelMode.DRIVING, TravelMode.of(true, true));
        Assertions.assertEquals(TravelMode.OTHER, TravelMode.of(true, false));
    }
}
