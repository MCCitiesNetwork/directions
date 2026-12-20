package com.minecraftcitiesnetwork.directions.navigation;

import org.jetbrains.annotations.NotNull;

/** One part of a trip: where it ends and how it is travelled. */
public record Leg(@NotNull Waypoint target, @NotNull LegKind kind) {
    public static @NotNull Leg walk(@NotNull Waypoint target) {
        return new Leg(target, LegKind.WALK);
    }

    public static @NotNull Leg ride(@NotNull Waypoint target) {
        return new Leg(target, LegKind.RIDE);
    }
}
