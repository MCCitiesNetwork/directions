package com.minecraftcitiesnetwork.directions.walk;

import com.minecraftcitiesnetwork.directions.i18n.TestMessages;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

class WalkStatsTest {
    private static List<String> described(WalkStats stats, int cachedChunks) {
        return stats.describe(cachedChunks).stream().map(TestMessages::text).toList();
    }


    @Test
    void percentilesOverRecordedSearches() {
        WalkStats stats = new WalkStats(() -> 0L);
        for (int ms = 1; ms <= 100; ms++) {
            stats.record(SearchResult.failed(SearchResult.Status.NO_ROUTE, 0, ms * 1_000_000L));
        }
        Assertions.assertEquals(50_000_000L, stats.percentileNanos(0.50));
        Assertions.assertEquals(95_000_000L, stats.percentileNanos(0.95));
        Assertions.assertEquals(100, stats.results(SearchResult.Status.NO_ROUTE));
    }

    @Test
    void rateCountsTheLastMinuteOnly() {
        AtomicLong clock = new AtomicLong();
        WalkStats stats = new WalkStats(clock::get);
        for (int i = 0; i < 30; i++) {
            stats.record(SearchResult.failed(SearchResult.Status.BUDGET, 0, 1));
        }
        Assertions.assertEquals(0.5, stats.searchesPerSecond(), 1e-9);
        clock.set(61_000);
        Assertions.assertEquals(0.0, stats.searchesPerSecond(), 1e-9);
    }

    @Test
    void worstPumpTickCoversTheLastMinute() {
        AtomicLong clock = new AtomicLong();
        WalkStats stats = new WalkStats(clock::get);
        stats.recordPumpTick(400_000);
        clock.set(61_000);
        stats.recordPumpTick(100_000);
        Assertions.assertEquals(400_000, stats.worstPumpNanos());
        clock.set(122_000);
        stats.recordPumpTick(50_000);
        Assertions.assertEquals(100_000, stats.worstPumpNanos());
    }

    @Test
    void hitRateAndDescription() {
        WalkStats stats = new WalkStats(() -> 0L);
        stats.cacheHit();
        stats.cacheHit();
        stats.cacheHit();
        stats.cacheMiss();
        Assertions.assertEquals(0.75, stats.hitRate(), 1e-9);
        Assertions.assertTrue(described(stats, 812).stream().anyMatch(line -> line.contains("812 chunks") && line.contains("75%")));
    }

    @Test
    void coarseResultsAreCountedAsGuided() {
        WalkStats stats = new WalkStats(() -> 0L);
        stats.record(new SearchResult(SearchResult.Status.PARTIAL, null, 0.0, 0, 1, true));
        stats.record(SearchResult.failed(SearchResult.Status.NO_ROUTE, 0, 1));
        Assertions.assertTrue(described(stats, 0).contains("Coarse: 1 guided, 0 fell back"));
    }

    @Test
    void coarseSearchTimesAreReported() {
        WalkStats stats = new WalkStats(() -> 0L);
        for (int ms = 1; ms <= 20; ms++) {
            stats.recordCoarse(ms * 1_000_000L);
        }
        Assertions.assertTrue(described(stats, 0).contains("Coarse search: p50 10.0 ms, p95 19.0 ms (last 20)"),
                described(stats, 0).toString());
    }

    @Test
    void fallbacksAreCounted() {
        WalkStats stats = new WalkStats(() -> 0L);
        stats.recordFallback();
        stats.recordFallback();
        Assertions.assertTrue(described(stats, 0).contains("Coarse: 0 guided, 2 fell back"));
    }
}
