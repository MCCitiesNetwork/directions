package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DriveSettingsParserTest {
    private final List<String> warnings = new ArrayList<>();

    @Test
    void defaultsParseWithoutWarnings() {
        Assertions.assertEquals(DriveSettings.DEFAULTS, DriveSettingsParser.parse(MainSettings.Driving.DEFAULTS, warnings::add));
        Assertions.assertTrue(warnings.isEmpty());
    }

    @Test
    void drivesAreRecordedWhenAskedFor() {
        Assertions.assertTrue(DriveSettingsParser.parse(new MainSettings.Driving(null, null, null, null, true, null),
                warnings::add).recordAutopilot());
    }

    @Test
    void outOfRangeFallsBackWithAWarningEach() {
        Assertions.assertEquals(DriveSettings.DEFAULTS,
                DriveSettingsParser.parse(new MainSettings.Driving(null, 1, 11, null, null, null), warnings::add));
        Assertions.assertEquals(2, warnings.size());
        Assertions.assertTrue(warnings.getFirst().contains("driving.turn-warning-seconds"), warnings.getFirst());
    }
}
