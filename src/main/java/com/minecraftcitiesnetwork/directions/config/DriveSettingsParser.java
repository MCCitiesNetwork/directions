package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.drive.DriveSettings;

import java.util.function.Consumer;

/** Validates the {@code driving} section: each bad value is reported and replaced by its default. */
public final class DriveSettingsParser {
    private DriveSettingsParser() {
    }

    public static DriveSettings parse(ConfigLoader.DrivingSection section, Consumer<String> warn) {
        DriveSettings defaults = DriveSettings.DEFAULTS;
        return new DriveSettings(
                section.enabled,
                intIn(warn, "turn-warning-seconds", section.turnWarningSeconds, 2, 15, defaults.turnWarningSeconds()),
                intIn(warn, "trail-seconds", section.trailSeconds, 1, 10, defaults.trailSeconds()));
    }

    private static int intIn(Consumer<String> warn, String key, int value, int min, int max, int fallback) {
        if (value < min || value > max) {
            warn.accept("driving." + key + " must be between " + min + " and " + max + "; using " + fallback);
            return fallback;
        }
        return value;
    }
}
