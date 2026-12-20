package com.minecraftcitiesnetwork.directions;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * The threads the plugin owns. The work is split so that none of it waits behind something slow of another kind.
 *
 * @param mainThread the server's own thread
 * @param files      config, road and region files, recorded drives, and warming up. One thread, so in order
 * @param graphs     saving and loading the walking graphs, which takes seconds. One thread, so in order
 * @param search     walking routes, and ways for autopilots past what stands on a road
 * @param link       keeping the walking graph up to date with captured chunks, below the searches in priority
 * @param build      building the walking graph of a world. One thread, so in order
 */
public record ExecutorState(@NotNull Executor mainThread, @NotNull ExecutorService files,
                            @NotNull ExecutorService graphs, @NotNull ExecutorService search,
                            @NotNull ExecutorService link, @NotNull ExecutorService build) {
    private static final int SEARCH_THREADS = 2;
    private static final long STOP_WAIT_SECONDS = 10;

    static @NotNull ExecutorState create(@NotNull Executor mainThread, @NotNull ClassLoader loader) {
        return new ExecutorState(mainThread,
                Executors.newSingleThreadExecutor(threads("Files", loader, Thread.NORM_PRIORITY)),
                Executors.newSingleThreadExecutor(threads("Coarse-IO", loader, Thread.NORM_PRIORITY)),
                Executors.newFixedThreadPool(SEARCH_THREADS, threads("Walk", loader, Thread.NORM_PRIORITY)),
                Executors.newSingleThreadExecutor(threads("CoarseLink", loader, Thread.MIN_PRIORITY)),
                Executors.newSingleThreadExecutor(threads("CoarseBuild", loader, Thread.NORM_PRIORITY)));
    }

    private static @NotNull ThreadFactory threads(@NotNull String name, @NotNull ClassLoader loader, int priority) {
        AtomicInteger number = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, "Directions-" + name + "-" + number.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(priority);
            thread.setContextClassLoader(loader);
            return thread;
        };
    }

    /** Ends every thread. What must be finished first, such as saving graphs, is waited for by what started it. */
    void shutdown(@NotNull Logger logger) {
        List<ExecutorService> owned = List.of(files, graphs, search, link, build);
        owned.forEach(ExecutorService::shutdownNow);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(STOP_WAIT_SECONDS);
        try {
            for (ExecutorService executor : owned) {
                if (!executor.awaitTermination(until - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                    logger.severe("Some background work did not stop within " + STOP_WAIT_SECONDS + " seconds");
                    return;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
