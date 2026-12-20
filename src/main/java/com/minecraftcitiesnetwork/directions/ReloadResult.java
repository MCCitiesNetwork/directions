package com.minecraftcitiesnetwork.directions;

/** How {@code /directions reload} went. */
public sealed interface ReloadResult {
    record Reloaded() implements ReloadResult {
    }

    /** A file could not be used. Everything is as it was, and the reason is in the log. */
    record Failed() implements ReloadResult {
    }
}
