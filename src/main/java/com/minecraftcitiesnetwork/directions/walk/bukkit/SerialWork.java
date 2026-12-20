package com.minecraftcitiesnetwork.directions.walk.bukkit;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Waiting for work on a thread that is shared, and so cannot be shut down to wait for it. */
final class SerialWork {
    private SerialWork() {
    }

    /**
     * Waits for everything {@code executor} was given before this call.
     *
     * @param executor one with a single thread, which does its work in order
     * @return false when it took longer than {@code seconds}, or the wait was interrupted
     */
    static boolean drain(@NotNull Executor executor, long seconds) {
        try {
            CompletableFuture.runAsync(() -> { }, executor).get(seconds, TimeUnit.SECONDS);
            return true;
        } catch (TimeoutException | ExecutionException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
