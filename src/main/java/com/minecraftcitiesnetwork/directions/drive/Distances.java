package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/** Distances as a driver reads them. */
public final class Distances {
    /** @param kilometres whether {@code amount} is in kilometres and not in metres */
    public record Rounded(@NotNull String amount, boolean kilometres) {
    }

    private Distances() {
    }

    /** To the block below 10, to the nearest 10 below 1000, then in kilometres. */
    public static @NotNull Rounded round(double blocks) {
        if (blocks < 9.5) {
            return new Rounded(String.valueOf(Math.round(blocks)), false);
        }
        if (blocks < 995) {
            return new Rounded(String.valueOf(Math.round(blocks / 10) * 10), false);
        }
        return new Rounded(String.format(Locale.ROOT, "%.1f", blocks / 1000), true);
    }
}
