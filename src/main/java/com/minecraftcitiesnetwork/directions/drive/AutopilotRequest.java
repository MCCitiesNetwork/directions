package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Refusal;
import java.util.HashSet;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A driver has asked for autopilot. It waits until they are on the route and off the keys. */
public final class AutopilotRequest {
    /** What to do this tick. */
    public sealed interface Step {
        record Start() implements Step {
        }

        record Wait() implements Step {
        }

        /** Keep waiting, and tell the driver what for. */
        record Say(@NotNull Waiting what) implements Step {
        }

        /** Waiting would not help. */
        record Refuse(@NotNull Refusal why) implements Step {
        }
    }

    /** What it waits for: a route, being on it, or the driver letting go of the keys. */
    public enum Waiting {
        FOR_ROUTE, FOR_ROAD, FOR_KEYS
    }

    private static final Set<Refusal> PASSING = Set.of(Refusal.NO_ROUTE, Refusal.OFF_ROAD);

    private final Set<Waiting> said = new HashSet<>();

    /**
     * @param refusal why it cannot start now, or null when it can
     * @param keys    whether the driver holds a movement key, which would end it as it started
     */
    public @NotNull Step next(@Nullable Refusal refusal, boolean keys) {
        if (refusal == null && !keys) {
            return new Step.Start();
        }
        if (refusal != null && !PASSING.contains(refusal)) {
            return new Step.Refuse(refusal);
        }
        Waiting reason = refusal == null ? Waiting.FOR_KEYS
                : refusal == Refusal.NO_ROUTE ? Waiting.FOR_ROUTE : Waiting.FOR_ROAD;
        return said.add(reason) ? new Step.Say(reason) : new Step.Wait();
    }
}
