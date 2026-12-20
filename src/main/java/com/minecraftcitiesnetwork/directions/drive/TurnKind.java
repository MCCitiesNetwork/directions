package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import java.util.Locale;

/** What to do at a junction. */
public enum TurnKind {
    KEEP_LEFT, KEEP_RIGHT, BEAR_LEFT, BEAR_RIGHT, TURN_LEFT, TURN_RIGHT, U_TURN, ROUNDABOUT;

    /** Its name in lang.yml. */
    public @NotNull String key() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
