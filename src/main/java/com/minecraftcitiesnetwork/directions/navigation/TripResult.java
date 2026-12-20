package com.minecraftcitiesnetwork.directions.navigation;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Set;

/** What came of asking for a trip. */
public sealed interface TripResult {
    /** WorldGuard does not look after the player's world. */
    record NoRegions() implements TripResult {
    }

    record NoSuchRegion(@NotNull String region) implements TripResult {
    }

    record InvalidCoordinates() implements TripResult {
    }

    /** The player is at {@code destination} already. */
    record AlreadyThere(@NotNull Waypoint destination) implements TripResult {
    }

    /** Started: the arrow leads straight there, as asked. */
    record Direct(@NotNull Waypoint destination) implements TripResult {
    }

    /** Started: no line goes there, so the arrow leads straight there instead. */
    record NoTransit(@NotNull Waypoint destination) implements TripResult {
    }

    /** Started: walking is the best way, {@code dx} blocks east and {@code dz} south. */
    record OnFoot(@NotNull Waypoint destination, double dx, double dz) implements TripResult {
    }

    /**
     * Started: by bus or train.
     *
     * @param farStart       no stop is within walking distance, so it starts from the nearest
     * @param farDestination the same at the other end
     */
    record ByTransit(@NotNull Waypoint destination, @NotNull List<Leg> legs, @NotNull List<Step> steps,
                     boolean farStart, boolean farDestination) implements TripResult {
    }

    /** One line of the instructions. Stops and lines are ids. */
    sealed interface Step {
        record WalkToStop(@NotNull String stop, double dx, double dz) implements Step {
        }

        record Ride(@NotNull Set<String> lines, @NotNull String from, @NotNull String to) implements Step {
        }

        record WalkBetween(@NotNull String from, @NotNull String to) implements Step {
        }

        record WalkToDestination(@NotNull String from) implements Step {
        }
    }
}
