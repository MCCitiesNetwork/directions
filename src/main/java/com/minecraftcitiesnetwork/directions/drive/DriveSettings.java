package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.ParticleSpec;
import org.jetbrains.annotations.NotNull;

/**
 * The {@code driving} section of config.yml, checked.
 *
 * @param turnWarningSeconds how long before a turn the label announces it
 * @param trailSeconds       how many seconds of road the trail covers
 * @param chat               whether the route and its turns are also said in chat
 * @param recordAutopilot    whether autopilots' drives are recorded in files
 * @param trailParticle      draws the trail
 * @param turnParticle       draws the trail through the next turn
 */
public record DriveSettings(boolean enabled, int turnWarningSeconds, int trailSeconds, boolean chat, boolean recordAutopilot,
                            @NotNull ParticleSpec trailParticle, @NotNull ParticleSpec turnParticle) {
    public static final DriveSettings DEFAULTS = new DriveSettings(true, 5, 4, true, false,
            new ParticleSpec("DUST", "#00E5FF", 2.5), new ParticleSpec("DUST", "#FFB000", 3.0));
}
