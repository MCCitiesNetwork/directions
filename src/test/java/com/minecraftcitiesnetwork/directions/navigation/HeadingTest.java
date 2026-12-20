package com.minecraftcitiesnetwork.directions.navigation;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HeadingTest {
    @ParameterizedTest
    @CsvSource({"0, -5, NORTH", "5, -5, NORTH_EAST", "5, 0, EAST", "5, 5, SOUTH_EAST", "0, 5, SOUTH", "-5, 5, SOUTH_WEST",
            "-5, 0, WEST", "-5, -5, NORTH_WEST", "-1, -50, NORTH"})
    void eastIsPositiveXAndSouthPositiveZ(double dx, double dz, Heading heading) {
        Assertions.assertEquals(heading, Heading.of(dx, dz));
    }
}
