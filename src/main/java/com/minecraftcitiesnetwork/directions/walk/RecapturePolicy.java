package com.minecraftcitiesnetwork.directions.walk;

import org.jetbrains.annotations.Nullable;

/**
 * When to read a changed chunk again. Quickly where a search has used it lately, because a trail may cross it;
 * slowly elsewhere, where only the whole-world graph wants it and a farm or a fountain changes it all day.
 */
public final class RecapturePolicy {
    static final long WANTED_MILLIS = 5 * 60 * 1000;
    static final long QUICK_MILLIS = 1000;
    static final long SLOW_MILLIS = 30_000;

    private RecapturePolicy() {
    }

    /**
     * @param capturedAt when the chunk was last read, or null if it never was
     * @param wantedAt   when a search last asked for it, or null if none has
     */
    public static boolean due(long now, @Nullable Long capturedAt, @Nullable Long wantedAt) {
        if (capturedAt == null) {
            return true;
        }
        boolean wanted = wantedAt != null && now - wantedAt <= WANTED_MILLIS;
        return now - capturedAt >= (wanted ? QUICK_MILLIS : SLOW_MILLIS);
    }
}
