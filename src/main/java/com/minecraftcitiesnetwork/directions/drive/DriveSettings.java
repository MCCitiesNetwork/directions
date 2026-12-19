package com.minecraftcitiesnetwork.directions.drive;

/**
 * The {@code driving} section of config.yml, checked.
 *
 * @param turnWarningSeconds how long before a turn the label announces it
 * @param trailSeconds       how many seconds of road the trail covers
 */
public record DriveSettings(boolean enabled, int turnWarningSeconds, int trailSeconds) {
    public static final DriveSettings DEFAULTS = new DriveSettings(true, 5, 4);
}
