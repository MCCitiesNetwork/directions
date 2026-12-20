package com.minecraftcitiesnetwork.directions.navigation;

import com.minecraftcitiesnetwork.directions.i18n.StatLine;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

/** How long navigation took each tick over the last minute, for {@code /directions debug walk}. */
final class TickTimes {
    private static final int TICKS = 1200;

    private final long[] nanos = new long[TICKS];
    private int count;
    private int next;

    void record(long taken) {
        nanos[next] = taken;
        next = (next + 1) % TICKS;
        count = Math.min(count + 1, TICKS);
    }

    /** @param key the line for what was timed */
    @NotNull StatLine describe(@NotNull String key, int players) {
        long[] sorted = Arrays.copyOf(nanos, count);
        Arrays.sort(sorted);
        double mean = Arrays.stream(sorted).average().orElse(0) / 1e6;
        return new StatLine(key, Map.of("p50", text(at(sorted, 0.5)), "mean", text(mean), "p95", text(at(sorted, 0.95)),
                "worst", text(at(sorted, 1)), "players", String.valueOf(players)));
    }

    private static @NotNull String text(double millis) {
        return String.format(Locale.ROOT, "%.3f", millis);
    }

    private static double at(long @NotNull [] sorted, double share) {
        return sorted.length == 0 ? 0 : sorted[(int) Math.ceil(share * sorted.length) - 1] / 1e6;
    }
}
