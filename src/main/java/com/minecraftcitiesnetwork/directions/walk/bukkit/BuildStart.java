package com.minecraftcitiesnetwork.directions.walk.bukkit;

/** What came of asking for a build of a world's walking graph. */
public sealed interface BuildStart {
    /** @param chunks how many it will read */
    record Started(int chunks) implements BuildStart {
    }

    /** @param chunks how many were left */
    record Resumed(int chunks) implements BuildStart {
    }

    record AlreadyRunning() implements BuildStart {
    }

    /** The graph there is now is still being read from its file. */
    record Loading() implements BuildStart {
    }

    record Disabled() implements BuildStart {
    }

    /** Stopped while it was still finding the chunks. */
    record Stopped() implements BuildStart {
    }

    /** The world's saved chunks could not be listed. The reason is in the log. */
    record NoChunks() implements BuildStart {
    }
}
