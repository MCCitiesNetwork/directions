package com.minecraftcitiesnetwork.directions.walk.coarse;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

class BuildRowsTest {
    @Test
    void rowsAdvanceOnlyInOrder() {
        BuildRows rows = new BuildRows();
        rows.open(0, 0, List.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(0, 1), new ChunkPos(0, 2)));
        Assertions.assertNull(rows.finish(new ChunkPos(0, 1)), "row 1 is done but row 0 is not");
        Assertions.assertNull(rows.finish(new ChunkPos(0, 0)), "row 0 still has a chunk outstanding");
        Assertions.assertEquals(new BuildProgress(0, 0, 1, false), rows.finish(new ChunkPos(1, 0)));
    }

    @Test
    void aSkippedChunkCountsAsFinished() {
        // The builder reports chunks that failed to load exactly like built ones; the row still completes.
        BuildRows rows = new BuildRows();
        rows.open(0, 0, List.of(new ChunkPos(0, 0), new ChunkPos(5, 0), new ChunkPos(0, 1)));
        Assertions.assertNull(rows.finish(new ChunkPos(0, 0)));
        Assertions.assertEquals(new BuildProgress(0, 0, 0, false), rows.finish(new ChunkPos(5, 0)));
    }

    @Test
    void aRegionsLastRowCompletingYieldsRow31() {
        BuildRows rows = new BuildRows();
        rows.open(-1, 2, List.of(new ChunkPos(-32, 64), new ChunkPos(-32, 74)));
        Assertions.assertEquals(new BuildProgress(-1, 2, 0, false), rows.finish(new ChunkPos(-32, 64)));
        Assertions.assertEquals(new BuildProgress(-1, 2, 31, false), rows.finish(new ChunkPos(-32, 74)));
    }

    @Test
    void aLaterRegionWaitsForTheEarlierOne() {
        BuildRows rows = new BuildRows();
        rows.open(0, 0, List.of(new ChunkPos(0, 0)));
        rows.open(0, 1, List.of(new ChunkPos(0, 32)));
        Assertions.assertNull(rows.finish(new ChunkPos(0, 32)));
        Assertions.assertEquals(new BuildProgress(0, 1, 31, false), rows.finish(new ChunkPos(0, 0)));
    }
}
