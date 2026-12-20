package com.minecraftcitiesnetwork.directions.navigation;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TickTimesTest {
    @Test
    void describesTheLastMinute() {
        TickTimes times = new TickTimes();
        Assertions.assertEquals("Arrow: p50 0.000 ms, mean 0.000 ms, p95 0.000 ms, worst 0.000 ms a tick (0 navigating)", times.describe("Arrow", 0));
        times.record(900_000_000);
        for (int i = 0; i < 1199; i++) {
            times.record(1_000_000);
        }
        Assertions.assertEquals("Arrow: p50 1.000 ms, mean 1.749 ms, p95 1.000 ms, worst 900.000 ms a tick (2 navigating)", times.describe("Arrow", 2));
        times.record(1_000_000);
        Assertions.assertEquals("Arrow: p50 1.000 ms, mean 1.000 ms, p95 1.000 ms, worst 1.000 ms a tick (2 navigating)", times.describe("Arrow", 2));
    }
}
