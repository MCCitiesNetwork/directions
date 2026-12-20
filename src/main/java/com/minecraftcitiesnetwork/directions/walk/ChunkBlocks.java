package com.minecraftcitiesnetwork.directions.walk;

import org.jetbrains.annotations.NotNull;

/** Read-only block kinds of one chunk, for {@link ColumnDecoder}. */
public interface ChunkBlocks {
    /** Lowest block height, inclusive. */
    int minY();

    /** Highest block height, exclusive. */
    int maxY();

    @NotNull BlockKind kind(int localX, int y, int localZ);
}
