package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.Bounds;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DriveReadoutTest {
    @ParameterizedTest
    @CsvSource({"3.4, 3m", "9.4, 9m", "14, 10m", "116, 120m", "994, 990m", "996, 1.0km", "1449, 1.4km", "12340, 12.3km"})
    void distancesAreRoundedForReading(double blocks, String text) { 
        Distances.Rounded rounded = Distances.round(blocks);
        Assertions.assertEquals(text, rounded.amount() + (rounded.kilometres() ? "km" : "m"));
    }

    @Test
    void theSideIsTheOneThePlayerSees() {
        Point east = new Point(1, 0, 0);
        Point here = new Point(0, 65, 0);
        Assertions.assertEquals(Bearing.AHEAD, Bearing.of(east, here, new Point(40, 65, 10)));
        Assertions.assertEquals(Bearing.RIGHT, Bearing.of(east, here, new Point(5, 65, 40)));
        Assertions.assertEquals(Bearing.LEFT, Bearing.of(east, here, new Point(5, 65, -40)));
        Assertions.assertEquals(Bearing.BEHIND, Bearing.of(east, here, new Point(-40, 65, 10)));
    }

    @Test
    void heightIsOnlyGivenWhenWhollyAboveOrBelow() {
        Bounds flat = new Bounds(0, 81, 0, 10, 85, 10);
        Assertions.assertEquals(16, HeightHint.blocks(flat, 65));
        Assertions.assertEquals(-15, HeightHint.blocks(flat, 100));
        Assertions.assertEquals(0, HeightHint.blocks(flat, 83));
        Assertions.assertEquals(0, HeightHint.blocks(flat, 80));
        Assertions.assertEquals(0, HeightHint.blocks(new Bounds(0, -64, 0, 10, 319, 10), 65));
        Assertions.assertEquals(0, HeightHint.blocks(new Bounds(0, Short.MIN_VALUE, 0, 10, Short.MAX_VALUE, 10), 65));
    }
}
