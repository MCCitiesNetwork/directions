package com.minecraftcitiesnetwork.directions.walk;

import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.StatLine;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.function.LongSupplier;

/** Counters and timings for {@code /directions debug walk}. Thread-safe. */
public final class WalkStats {
    private static final int SAMPLES = 512;
    private static final long MINUTE = 60_000;

    private final LongSupplier millis;
    private final long[] durations = new long[SAMPLES];
    private final long[] coarseDurations = new long[SAMPLES];
    private int coarseStored;
    private int coarseNext;
    private final EnumMap<SearchResult.Status, Long> results = new EnumMap<>(SearchResult.Status.class);
    private final ArrayDeque<Long> recent = new ArrayDeque<>();
    private int stored;
    private int next;
    private long hits;
    private long misses;
    private long guided;
    private long fallbacks;
    private long worstPump;
    private long previousWorstPump;
    private long pumpWindowStart;

    public WalkStats(@NotNull LongSupplier millisClock) {
        this.millis = millisClock;
        this.pumpWindowStart = millisClock.getAsLong();
    }

    public synchronized void record(@NotNull SearchResult result) {
        durations[next] = result.nanos();
        next = (next + 1) % SAMPLES;
        stored = Math.min(stored + 1, SAMPLES);
        results.merge(result.status(), 1L, Long::sum);
        if (result.coarse()) {
            guided++;
        }
        long now = millis.getAsLong();
        recent.addLast(now);
        prune(now);
    }

    /** Time one search spent planning over the coarse graph. */
    public synchronized void recordCoarse(long nanos) {
        coarseDurations[coarseNext] = nanos;
        coarseNext = (coarseNext + 1) % SAMPLES;
        coarseStored = Math.min(coarseStored + 1, SAMPLES);
    }

    /** A search had a graph and a goal beyond the window, but the coarse graph did not lead it. */
    public synchronized void recordFallback() {
        fallbacks++;
    }

    public synchronized void cacheHit() {
        hits++;
    }

    public synchronized void cacheMiss() {
        misses++;
    }

    public synchronized void recordPumpTick(long nanos) {
        long now = millis.getAsLong();
        if (now - pumpWindowStart >= MINUTE) {
            previousWorstPump = worstPump;
            worstPump = 0;
            pumpWindowStart = now;
        }
        worstPump = Math.max(worstPump, nanos);
    }

    public synchronized double searchesPerSecond() {
        prune(millis.getAsLong());
        return recent.size() / 60.0;
    }

    public synchronized long percentileNanos(double p) {
        return percentile(durations, stored, p);
    }

    public synchronized long coarsePercentileNanos(double p) {
        return percentile(coarseDurations, coarseStored, p);
    }

    private static long percentile(long @NotNull [] samples, int count, double p) {
        if (count == 0) {
            return 0;
        }
        long[] copy = Arrays.copyOf(samples, count);
        Arrays.sort(copy);
        int index = (int) Math.ceil(p * count) - 1;
        return copy[Math.max(0, Math.min(count - 1, index))];
    }

    public synchronized long results(SearchResult.@NotNull Status status) {
        return results.getOrDefault(status, 0L);
    }

    public synchronized double hitRate() {
        long total = hits + misses;
        return total == 0 ? 1.0 : (double) hits / total;
    }

    /** The slowest chunk-capture tick over the last one to two minutes. */
    public synchronized long worstPumpNanos() {
        return Math.max(worstPump, previousWorstPump);
    }

    public synchronized @NotNull List<StatLine> describe(int cachedChunks) {
        Map<String, String> counts = new HashMap<>();
        for (SearchResult.Status status : SearchResult.Status.values()) {
            counts.put(status.name().toLowerCase(Locale.ROOT).replace('_', '-'), String.valueOf(results(status)));
        }
        return List.of(
                new StatLine(MessageKeys.DEBUG_SEARCHES, Map.of("rate", String.format(Locale.ROOT, "%.2f", searchesPerSecond()))),
                new StatLine(MessageKeys.DEBUG_SEARCH_TIME, Map.of("p50", millis(percentileNanos(0.50)),
                        "p95", millis(percentileNanos(0.95)), "count", String.valueOf(stored))),
                new StatLine(MessageKeys.DEBUG_RESULTS, counts),
                new StatLine(MessageKeys.DEBUG_CHUNK_CACHE, Map.of("chunks", String.valueOf(cachedChunks),
                        "hits", String.format(Locale.ROOT, "%.0f", hitRate() * 100))),
                new StatLine(MessageKeys.DEBUG_CAPTURE,
                        Map.of("worst", String.format(Locale.ROOT, "%.2f", worstPumpNanos() / 1e6))),
                new StatLine(MessageKeys.DEBUG_COARSE,
                        Map.of("guided", String.valueOf(guided), "fallbacks", String.valueOf(fallbacks))),
                new StatLine(MessageKeys.DEBUG_COARSE_TIME, Map.of("p50", millis(coarsePercentileNanos(0.50)),
                        "p95", millis(coarsePercentileNanos(0.95)), "count", String.valueOf(coarseStored))));
    }

    private static @NotNull String millis(long nanos) {
        return String.format(Locale.ROOT, "%.1f", nanos / 1e6);
    }

    private void prune(long now) {
        while (!recent.isEmpty() && now - recent.peekFirst() > MINUTE) {
            recent.pollFirst();
        }
    }
}
