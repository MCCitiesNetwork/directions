package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import com.minecraftcitiesnetwork.directions.walk.ParticleSpec;
import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

import java.util.List;
import java.util.Map;

/**
 * config.yml as it is written, before its values are checked. Numbers and switches are boxed because 0 and
 * false are values an operator may choose: a key they left out is null, and gets its default here.
 */
@ConfigSerializable
public record MainSettings(
        @Setting("transfer-penalty") Double transferPenalty,
        @Setting("max-walking-distance") Double maxWalkingDistance,
        @Setting("stop-arrival-buffer") Double stopArrivalBuffer,
        @Setting("next-stop-notify-distance") Double nextStopNotifyDistance,
        @Setting("departure-clearance-radius") Double departureClearanceRadius,
        @Setting("coordinate-arrival-radius") Double coordinateArrivalRadius,
        @Setting("walking-transfer-policy") String walkingTransferPolicy,
        @Setting("lines") Map<String, LineSettings> lines,
        @Setting("walking-paths") WalkingPaths walkingPaths,
        @Setting("driving") Driving driving
) {
    public MainSettings {
        transferPenalty = or(transferPenalty, 50.0);
        maxWalkingDistance = or(maxWalkingDistance, 150.0);
        stopArrivalBuffer = or(stopArrivalBuffer, 5.0);
        nextStopNotifyDistance = or(nextStopNotifyDistance, 15.0);
        departureClearanceRadius = or(departureClearanceRadius, 5.0);
        coordinateArrivalRadius = or(coordinateArrivalRadius, 5.0);
        walkingTransferPolicy = orText(walkingTransferPolicy, "shared-mode-only");
        lines = or(lines, Map.of());
        walkingPaths = or(walkingPaths, WalkingPaths.DEFAULTS);
        driving = or(driving, Driving.DEFAULTS);
    }

    private static <T> @NotNull T or(@Nullable T value, @NotNull T fallback) {
        return value == null ? fallback : value;
    }

    private static @NotNull String orText(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    /** A line and the region ids of its stops, in order. */
    @ConfigSerializable
    public record LineSettings(
            @Setting("type") String type,
            @Setting("cost-model") String costModel,
            @Setting("stops") List<String> stops
    ) {
        public LineSettings {
            type = or(type, "bus");
            costModel = or(costModel, "distance");
            stops = or(stops, List.of());
        }
    }

    @ConfigSerializable
    public record Driving(
            @Setting("enabled") Boolean enabled,
            @Setting("turn-warning-seconds") Integer turnWarningSeconds,
            @Setting("trail-seconds") Integer trailSeconds,
            @Setting("chat") Boolean chat,
            @Setting("record-autopilot") Boolean recordAutopilot,
            @Setting("particles") DrivingParticles particles
    ) {
        public static final Driving DEFAULTS = new Driving(null, null, null, null, null, null);

        public Driving {
            DriveSettings defaults = DriveSettings.DEFAULTS;
            enabled = or(enabled, defaults.enabled());
            turnWarningSeconds = or(turnWarningSeconds, defaults.turnWarningSeconds());
            trailSeconds = or(trailSeconds, defaults.trailSeconds());
            chat = or(chat, defaults.chat());
            recordAutopilot = or(recordAutopilot, defaults.recordAutopilot());
            particles = or(particles, new DrivingParticles(null, null));
        }
    }

    @ConfigSerializable
    public record DrivingParticles(
            @Setting("trail") Particle trail,
            @Setting("turn") Particle turn
    ) {
        public DrivingParticles {
            trail = or(trail, Particle.of(DriveSettings.DEFAULTS.trailParticle()));
            turn = or(turn, Particle.of(DriveSettings.DEFAULTS.turnParticle()));
        }
    }

    @ConfigSerializable
    public record WalkingPaths(
            @Setting("enabled") Boolean enabled,
            @Setting("window-radius") Integer windowRadius,
            @Setting("time-budget-ms") Long timeBudgetMs,
            @Setting("max-expansions") Integer maxExpansions,
            @Setting("snapshots-per-tick") Integer snapshotsPerTick,
            @Setting("capture-wait-ms") Long captureWaitMs,
            @Setting("cache-max-chunks") Integer cacheMaxChunks,
            @Setting("max-drop") Integer maxDrop,
            @Setting("water-cost") Double waterCost,
            @Setting("climb-cost") Double climbCost,
            @Setting("door-cost") Double doorCost,
            @Setting("extend-distance") Double extendDistance,
            @Setting("off-route-distance") Double offRouteDistance,
            @Setting("replan-cooldown-ms") Long replanCooldownMs,
            @Setting("trail-length") Integer trailLength,
            @Setting("trail-refresh-ticks") Integer trailRefreshTicks,
            @Setting("pulse-step") Integer pulseStep,
            @Setting("arrow-look-ahead") Double arrowLookAhead,
            @Setting("particles") WalkingParticles particles,
            @Setting("coarse") Coarse coarse
    ) {
        public static final WalkingPaths DEFAULTS = new WalkingPaths(null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null);

        public WalkingPaths {
            WalkSettings defaults = WalkSettings.DEFAULTS;
            enabled = or(enabled, defaults.enabled());
            windowRadius = or(windowRadius, defaults.windowRadius());
            timeBudgetMs = or(timeBudgetMs, defaults.timeBudgetMillis());
            maxExpansions = or(maxExpansions, defaults.maxExpansions());
            snapshotsPerTick = or(snapshotsPerTick, defaults.snapshotsPerTick());
            captureWaitMs = or(captureWaitMs, defaults.captureWaitMillis());
            cacheMaxChunks = or(cacheMaxChunks, defaults.cacheMaxChunks());
            maxDrop = or(maxDrop, defaults.maxDrop());
            waterCost = or(waterCost, defaults.waterCost());
            climbCost = or(climbCost, defaults.climbCost());
            doorCost = or(doorCost, defaults.doorCost());
            extendDistance = or(extendDistance, defaults.extendDistance());
            offRouteDistance = or(offRouteDistance, defaults.offRouteDistance());
            replanCooldownMs = or(replanCooldownMs, defaults.replanCooldownMillis());
            trailLength = or(trailLength, defaults.trailLength());
            trailRefreshTicks = or(trailRefreshTicks, defaults.trailRefreshTicks());
            pulseStep = or(pulseStep, defaults.pulseStep());
            arrowLookAhead = or(arrowLookAhead, defaults.arrowLookAhead());
            particles = or(particles, new WalkingParticles(null, null, null));
            coarse = or(coarse, new Coarse(null, null, null));
        }
    }

    @ConfigSerializable
    public record Coarse(
            @Setting("enabled") Boolean enabled,
            @Setting("build-chunks-per-tick") Integer buildChunksPerTick,
            @Setting("max-expansions") Integer maxExpansions
    ) {
        public Coarse {
            WalkSettings.CoarseSettings defaults = WalkSettings.CoarseSettings.DEFAULTS;
            enabled = or(enabled, defaults.enabled());
            buildChunksPerTick = or(buildChunksPerTick, defaults.buildChunksPerTick());
            maxExpansions = or(maxExpansions, defaults.maxExpansions());
        }
    }

    @ConfigSerializable
    public record WalkingParticles(
            @Setting("trail") Particle trail,
            @Setting("pulse") Particle pulse,
            @Setting("end") Particle end
    ) {
        public WalkingParticles {
            trail = or(trail, Particle.of(WalkSettings.DEFAULTS.trailParticle()));
            pulse = or(pulse, Particle.of(WalkSettings.DEFAULTS.pulseParticle()));
            end = or(end, Particle.of(WalkSettings.DEFAULTS.endParticle()));
        }
    }

    @ConfigSerializable
    public record Particle(
            @Setting("type") String type,
            @Setting("color") String color,
            @Setting("size") Double size
    ) {
        public Particle {
            type = or(type, "DUST");
            color = or(color, "").trim();
            size = or(size, 1.0);
        }

        static @NotNull Particle of(@NotNull ParticleSpec spec) {
            return new Particle(spec.type(), spec.color(), spec.size());
        }
    }
}
