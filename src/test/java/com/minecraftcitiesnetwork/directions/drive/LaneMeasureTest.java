package com.minecraftcitiesnetwork.directions.drive;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LaneMeasureTest {
    /** A road 7 wide, east along z 0, with kerbs a block high at z -4 and z 4. The ground is at 64. */
    private static LaneFitterTest.Yard kerbed() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int x = -10; x <= 110; x++) {
            yard.put(x, 64, -4, 1);
            yard.put(x, 64, 4, 1);
        }
        return yard;
    }

    private static Road road() {
        return new Road(0, 1, 2, false, 7, false, false, false, false, null,
                new Line(List.of(new Point(0, 63, 0), new Point(100, 63, 0))));
    }

    @Test
    void eachWayDrivesInTheMiddleOfItsOwnSideOfADivider() {
        LaneFitterTest.Yard yard = kerbed();
        // Slabs down z 0, just right of the line, with a post every seventh block.
        for (int x = -10; x <= 110; x++) yard.put(x, 64, 0, x % 7 == 0 ? 1.5 : 0.5);
        Road.Lanes lanes = LaneMeasure.measure(road(), yard);
        Assertions.assertNotNull(lanes);
        // East, south is right: z 1 to 4, so 2.5. West, north is right: z -3 to 0, so 1.5 right of the line.
        Assertions.assertEquals(2.5, lanes.forward(), 0.15);
        Assertions.assertEquals(1.5, lanes.backward(), 0.15);
    }

    @Test
    void aRoadWithNoDividerIsLeftToItsWidth() {
        Assertions.assertNull(LaneMeasure.measure(road(), kerbed()));
    }

    @Test
    void aDividerAlongLessThanHalfTheRoadIsNotEnough() {
        LaneFitterTest.Yard yard = kerbed();
        for (int x = 0; x <= 40; x++) yard.put(x, 64, 0, 0.5);
        Assertions.assertNull(LaneMeasure.measure(road(), yard));
    }

    @Test
    void slabsWellOffTheMiddleMarkLanesAndDivideNothing() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int x = -10; x <= 110; x++) {
            yard.put(x, 64, -11, 1).put(x, 64, 11, 1);
            yard.put(x, 64, 4, 0.5);
        }
        Road wide = new Road(0, 1, 2, false, 21, false, false, false, false, null,
                new Line(List.of(new Point(0, 63, 0), new Point(100, 63, 0))));
        Assertions.assertNull(LaneMeasure.measure(wide, yard));
    }

    @Test
    void aCarriagewayWithNoEdgeInSightIsNotMeasured() {
        // A square as high as the road on one side: the lane on that side could be anywhere in it.
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int x = -10; x <= 110; x++) yard.put(x, 64, -4, 1).put(x, 64, 0, 0.5);
        Assertions.assertNull(LaneMeasure.measure(road(), yard));
    }

    @Test
    void aSurfaceOfBlocksAShadeLowerIsStillTheRoad() {
        LaneFitterTest.Yard yard = kerbed();
        for (int x = -10; x <= 110; x++) {
            yard.put(x, 64, 0, 0.5);
            // Paths a sixteenth lower, here and there across the road.
            if (x % 3 == 0) yard.put(x, 63, 2, 0.9375).put(x, 63, -2, 0.9375);
        }
        Road.Lanes lanes = LaneMeasure.measure(road(), yard);
        Assertions.assertNotNull(lanes);
        Assertions.assertEquals(2.5, lanes.forward(), 0.15);
    }
}
