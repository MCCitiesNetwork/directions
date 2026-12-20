package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import java.util.Locale;

/** Distances as a driver reads them. */
public final class Distances {
    private Distances() {
    }

    /** To the block below 10, to the nearest 10 below 1000, then in kilometres. */
    public static @NotNull String text(double blocks) {
        if (blocks < 9.5) {
            return Math.round(blocks) + "m";
        }
        if (blocks < 995) {
            return Math.round(blocks / 10) * 10 + "m";
        }
        return String.format(Locale.ROOT, "%.1fkm", blocks / 1000);
    }
}
