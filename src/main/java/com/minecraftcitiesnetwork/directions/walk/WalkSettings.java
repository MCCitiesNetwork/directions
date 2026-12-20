package com.minecraftcitiesnetwork.directions.walk;

import org.jetbrains.annotations.NotNull;

/** Everything under {@code walking-paths:} in config.yml, validated. Immutable. */
public record WalkSettings(
        boolean enabled,
        int windowRadius,
        long timeBudgetMillis,
        int maxExpansions,
        int snapshotsPerTick,
        long captureWaitMillis,
        int cacheMaxChunks,
        int maxDrop,
        double waterCost,
        double climbCost,
        double doorCost,
        double extendDistance,
        double offRouteDistance,
        long replanCooldownMillis,
        int trailLength,
        int trailRefreshTicks,
        int pulseStep,
        double arrowLookAhead,
        @NotNull ParticleSpec trailParticle,
        @NotNull ParticleSpec pulseParticle,
        @NotNull ParticleSpec endParticle,
        @NotNull CoarseSettings coarse
) {
    public static final WalkSettings DEFAULTS = new WalkSettings(
            true, 80, 50, 200_000, 6, 1500, 4096, 3, 2.5, 2.0, 1.5, 48, 6, 2000, 40, 10, 4, 6,
            new ParticleSpec("DUST", "#00E5FF", 1.8),
            new ParticleSpec("DUST", "#FFFFFF", 2.8),
            new ParticleSpec("HAPPY_VILLAGER", "", 1.0),
            CoarseSettings.DEFAULTS);

    /** Whole-world routing: the coarse graph build rate and its search limit. */
    public record CoarseSettings(boolean enabled, int buildChunksPerTick, int maxExpansions) {
        public static final CoarseSettings DEFAULTS = new CoarseSettings(true, 4, 50_000);
    }

    public @NotNull WalkerProfile walker() {
        return new WalkerProfile(maxDrop, waterCost, climbCost, doorCost);
    }

    public GuidePolicy.@NotNull Tuning tuning() {
        return new GuidePolicy.Tuning(extendDistance, offRouteDistance, replanCooldownMillis);
    }
}
