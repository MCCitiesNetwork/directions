package com.minecraftcitiesnetwork.directions.drive;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class VehicleBodyTest {
    private static final AutopilotVehicle CAR = new AutopilotVehicle(1, 8, 0.04, 2.3, 2.3, 1.12);

    /** Where a car facing east at 0.5, 0.5 stands. */
    private static double stand(RoadBlocks blocks, double from) {
        return new VehicleBody(blocks, CAR, 0).stand(0.5, 0.5, 1, 0, from);
    }

    @Test
    void itStandsOnFlatGround() {
        Assertions.assertEquals(64, stand(new LaneFitterTest.Yard(), 64));
        Assertions.assertEquals(64, stand(RoadBlocks.UNKNOWN, 64));
    }

    @Test
    void itFitsBesideAPostButNotOverOne() {
        Assertions.assertEquals(64, stand(new LaneFitterTest.Yard().put(2, 64, 2, 1.5), 64));
        Assertions.assertTrue(Double.isNaN(stand(new LaneFitterTest.Yard().put(2, 64, 1, 1.5), 64)));
        Assertions.assertTrue(Double.isNaN(stand(new LaneFitterTest.Yard().put(-2, 64, 1, 1.5), 64)));
    }

    @Test
    void itClimbsAKerbAndStandsOnIt() {
        Assertions.assertEquals(65, stand(new LaneFitterTest.Yard().put(2, 64, 0, 1), 64));
    }

    @Test
    void itDoesNotClimbAFenceFromASlab() {
        // Its top is a block above the slab, but nobody drives along a fence.
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard().put(2, 64, 0, 1.5);
        Assertions.assertTrue(Double.isNaN(stand(yard, 64.5)));
    }

    @Test
    void itDoesNotClimbAFenceWithOneSideOnAKerb() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard().put(2, 64, 0, 1.5);
        for (int x = -3; x < 2; x++) yard.put(x, 64, 1, 1);
        Assertions.assertTrue(Double.isNaN(stand(yard, 65)));
    }

    @Test
    void itDrivesOverAWallSunkIntoTheRoad() {
        Assertions.assertEquals(64.5, stand(new LaneFitterTest.Yard().put(2, 63, 0, 1.5), 64));
    }

    @Test
    void itDoesNotHangOverADrop() {
        Assertions.assertTrue(Double.isNaN(stand((x, y, z) -> 0, 64)));
    }
}
