package com.minecraftcitiesnetwork.directions.walk.bukkit;

import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import org.jetbrains.annotations.NotNull;

import java.util.logging.Logger;

/**
 * The particles of a trail, resolved once per config load.
 *
 * @param accent draws the part of the trail a guide wants noticed
 */
public record TrailStyle(@NotNull ParticleStyle trail, @NotNull ParticleStyle pulse, @NotNull ParticleStyle end,
        @NotNull ParticleStyle accent) {
    private static final String WALKING = "walking-paths.particles.";
    private static final String DRIVING = "driving.particles.";

    public static @NotNull TrailStyle walking(@NotNull WalkSettings settings, @NotNull Logger log) {
        WalkSettings d = WalkSettings.DEFAULTS;
        ParticleStyle trail = ParticleStyle.parse(WALKING + "trail", settings.trailParticle(), d.trailParticle(), log);
        return new TrailStyle(trail, pulse(settings, log),
                ParticleStyle.parse(WALKING + "end", settings.endParticle(), d.endParticle(), log), trail);
    }

    /** A road's trail shares the walking trail's pulse; it has no end marker. */
    public static @NotNull TrailStyle driving(@NotNull DriveSettings settings, @NotNull WalkSettings walk,
            @NotNull Logger log) {
        DriveSettings d = DriveSettings.DEFAULTS;
        ParticleStyle trail = ParticleStyle.parse(DRIVING + "trail", settings.trailParticle(), d.trailParticle(), log);
        return new TrailStyle(trail, pulse(walk, log), trail,
                ParticleStyle.parse(DRIVING + "turn", settings.turnParticle(), d.turnParticle(), log));
    }

    private static @NotNull ParticleStyle pulse(@NotNull WalkSettings settings, @NotNull Logger log) {
        return ParticleStyle.parse(WALKING + "pulse", settings.pulseParticle(), WalkSettings.DEFAULTS.pulseParticle(), log);
    }
}
