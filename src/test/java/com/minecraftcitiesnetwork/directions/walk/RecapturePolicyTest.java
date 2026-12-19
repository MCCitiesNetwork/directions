package com.minecraftcitiesnetwork.directions.walk;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecapturePolicyTest {
    private static final long NOW = 10_000_000;

    @Test
    void aChunkInUseIsReadAgainAfterASecond() {
        assertTrue(RecapturePolicy.due(NOW, NOW - 1000, NOW - 1000));
        assertFalse(RecapturePolicy.due(NOW, NOW - 999, NOW - 1000));
    }

    @Test
    void aChunkNobodyUsesWaitsLonger() {
        assertFalse(RecapturePolicy.due(NOW, NOW - 29_999, null));
        assertTrue(RecapturePolicy.due(NOW, NOW - 30_000, null));
        assertFalse(RecapturePolicy.due(NOW, NOW - 1000, NOW - RecapturePolicy.WANTED_MILLIS - 1));
    }

    @Test
    void aChunkNeverReadIsDue() {
        assertTrue(RecapturePolicy.due(NOW, null, null));
    }
}
