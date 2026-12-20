package com.minecraftcitiesnetwork.directions.walk;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RecapturePolicyTest {
    private static final long NOW = 10_000_000;

    @Test
    void aChunkInUseIsReadAgainAfterASecond() {
        Assertions.assertTrue(RecapturePolicy.due(NOW, NOW - 1000, NOW - 1000));
        Assertions.assertFalse(RecapturePolicy.due(NOW, NOW - 999, NOW - 1000));
    }

    @Test
    void aChunkNobodyUsesWaitsLonger() {
        Assertions.assertFalse(RecapturePolicy.due(NOW, NOW - 29_999, null));
        Assertions.assertTrue(RecapturePolicy.due(NOW, NOW - 30_000, null));
        Assertions.assertFalse(RecapturePolicy.due(NOW, NOW - 1000, NOW - RecapturePolicy.WANTED_MILLIS - 1));
    }

    @Test
    void aChunkNeverReadIsDue() {
        Assertions.assertTrue(RecapturePolicy.due(NOW, null, null));
    }
}
