package com.minecraftcitiesnetwork.directions.navigation;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.Locale;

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

    @NotNull String describe(@NotNull String what, int players) {
        long[] sorted = Arrays.copyOf(nanos, count);
        Arrays.sort(sorted);
        double mean = Arrays.stream(sorted).average().orElse(0) / 1e6;
        return String.format(Locale.ROOT, "%s: p50 %.3f ms, mean %.3f ms, p95 %.3f ms, worst %.3f ms a tick (%d navigating)", what,
                at(sorted, 0.5), mean,
                at(sorted, 0.95), at(sorted, 1), players);
    }

    private static double at(long @NotNull [] sorted, double share) {
        return sorted.length == 0 ? 0 : sorted[(int) Math.ceil(share * sorted.length) - 1] / 1e6;
    }
}
