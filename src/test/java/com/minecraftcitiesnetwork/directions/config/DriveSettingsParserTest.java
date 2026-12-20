package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DriveSettingsParserTest {
    @Test
    void defaultsParseWithoutWarnings() {
        List<String> warnings = new ArrayList<>();
        Assertions.assertEquals(DriveSettings.DEFAULTS, DriveSettingsParser.parse(new ConfigLoader.DrivingSection(), warnings::add));
        Assertions.assertTrue(warnings.isEmpty());
    }

    @Test
    void outOfRangeFallsBackWithAWarningEach() {
        ConfigLoader.DrivingSection section = new ConfigLoader.DrivingSection();
        section.turnWarningSeconds = 1;
        section.trailSeconds = 11;
        List<String> warnings = new ArrayList<>();
        Assertions.assertEquals(DriveSettings.DEFAULTS, DriveSettingsParser.parse(section, warnings::add));
        Assertions.assertEquals(2, warnings.size());
        Assertions.assertTrue(warnings.getFirst().contains("driving.turn-warning-seconds"), warnings.getFirst());
    }
}
