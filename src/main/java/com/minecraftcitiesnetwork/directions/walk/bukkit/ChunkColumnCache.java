package com.minecraftcitiesnetwork.directions.walk.bukkit;

import java.util.HashMap;
import com.minecraftcitiesnetwork.directions.walk.RecapturePolicy;
import com.minecraftcitiesnetwork.directions.walk.ColumnChunk;
import com.minecraftcitiesnetwork.directions.walk.ColumnDecoder;
import com.minecraftcitiesnetwork.directions.walk.ColumnStore;
import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import com.minecraftcitiesnetwork.directions.walk.WalkStats;
import com.minecraftcitiesnetwork.directions.walk.Window;
import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Keeps {@link ColumnStore} filled with the loaded chunks searches need. Snapshots are taken on the
 * main thread, at most {@code snapshots-per-tick} per tick, and decoded on the search pool. Never
 * loads a chunk. {@link RecapturePolicy} says how soon a changed chunk is re-captured.
 */
public final class ChunkColumnCache {
    /** No more snapshots are started in a tick that has spent this long on them. */
    private static final long SNAPSHOT_NANOS = 1_000_000;
    static final long STALE_AFTER_MILLIS = 5 * 60 * 1000;

    record ChunkKey(@NotNull UUID world, int x, int z) {
    }

    /** Told about every chunk stored in the {@link ColumnStore}, on the main thread, right after it is stored. */
    interface CapturedListener {
        void captured(@NotNull UUID world, int chunkX, int chunkZ);
    }

    private final JavaPlugin plugin;
    private final ColumnStore store;
    private final MaterialKinds kinds;
    private final Executor decoder;
    private final Executor mainThread;
    private final WalkSettings settings;
    private final WalkStats stats;
    private final CapturedListener onCaptured;
    private final ArrayDeque<ChunkKey> queue = new ArrayDeque<>();
    private final Set<ChunkKey> dirty = new HashSet<>();
    private final Map<ChunkKey, CompletableFuture<Void>> pending = new ConcurrentHashMap<>();
    private final Map<ChunkKey, Long> capturedAt = new ConcurrentHashMap<>();
    /** When a search last asked for each chunk. Main thread. */
    private final Map<ChunkKey, Long> wantedAt = new HashMap<>();
    private BukkitTask task;

    ChunkColumnCache(@NotNull JavaPlugin plugin, @NotNull ColumnStore store, @NotNull MaterialKinds kinds,
            @NotNull Executor decoder, @NotNull Executor mainThread,
                     @NotNull WalkSettings settings, @NotNull WalkStats stats, @NotNull CapturedListener onCaptured) {
        this.plugin = plugin;
        this.store = store;
        this.kinds = kinds;
        this.decoder = decoder;
        this.mainThread = mainThread;
        this.settings = settings;
        this.stats = stats;
        this.onCaptured = onCaptured;
    }

    void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::pump, 1L, 1L);
    }

    void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        queue.clear();
        dirty.clear();
        pending.values().forEach(f -> f.complete(null));
        pending.clear();
        capturedAt.clear();
        wantedAt.clear();
        store.clear();
    }

    /**
     * Main thread. Queues every loaded, uncaptured chunk under the window. Completes when they are
     * all captured, or after {@code capture-wait-ms}, whichever comes first.
     */
    @NotNull CompletableFuture<Void> capture(@NotNull World world, @NotNull Window window) {
        UUID id = world.getUID();
        List<CompletableFuture<Void>> waits = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (int[] c : nearestFirst(window)) {
            int cx = c[0];
            int cz = c[1];
            ChunkKey key = new ChunkKey(id, cx, cz);
            wantedAt.put(key, now);
            if (store.contains(id, cx, cz)) {
                Long at = capturedAt.get(key);
                boolean stale = at != null && now - at > STALE_AFTER_MILLIS && world.isChunkLoaded(cx, cz);
                if (!stale) {
                    stats.cacheHit();
                    continue;
                }
            } else if (!world.isChunkLoaded(cx, cz)) {
                continue;
            }
            if (!pending.containsKey(key)) {
                stats.cacheMiss();
            }
            waits.add(enqueue(key));
        }
        if (waits.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.allOf(waits.toArray(new CompletableFuture[0]))
                .completeOnTimeout(null, settings.captureWaitMillis(), TimeUnit.MILLISECONDS);
    }

    /** The window's chunks ordered by squared distance from its centre chunk, ties by x then z. */
    static @NotNull List<int[]> nearestFirst(@NotNull Window window) {
        int minCx = window.minX() >> 4;
        int maxCx = window.maxX() >> 4;
        int minCz = window.minZ() >> 4;
        int maxCz = window.maxZ() >> 4;
        int centreX = ((window.minX() + window.maxX()) / 2) >> 4;
        int centreZ = ((window.minZ() + window.maxZ()) / 2) >> 4;
        List<int[]> chunks = new ArrayList<>();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                chunks.add(new int[] {cx, cz});
            }
        }
        chunks.sort(Comparator
                .comparingLong((int[] c) -> (long) (c[0] - centreX) * (c[0] - centreX) + (long) (c[1] - centreZ) * (c[1] - centreZ))
                .thenComparingInt(c -> c[0])
                .thenComparingInt(c -> c[1]));
        return chunks;
    }

    /** Main thread. A block in this chunk changed. */
    void markDirty(@NotNull World world, int chunkX, int chunkZ) {
        dirty.add(new ChunkKey(world.getUID(), chunkX, chunkZ));
    }

    /** Main thread. The chunk unloaded. */
    void evict(@NotNull World world, int chunkX, int chunkZ) {
        ChunkKey key = new ChunkKey(world.getUID(), chunkX, chunkZ);
        store.remove(key.world(), chunkX, chunkZ);
        capturedAt.remove(key);
        wantedAt.remove(key);
        dirty.remove(key);
    }

    private @NotNull CompletableFuture<Void> enqueue(@NotNull ChunkKey key) {
        return pending.computeIfAbsent(key, k -> {
            queue.add(k);
            return new CompletableFuture<>();
        });
    }

    private void pump() {
        long started = System.nanoTime();
        long now = System.currentTimeMillis();
        for (Iterator<ChunkKey> it = dirty.iterator(); it.hasNext(); ) {
            ChunkKey key = it.next();
            if (pending.containsKey(key)) {
                continue;
            }
            if (!RecapturePolicy.due(now, capturedAt.get(key), wantedAt.get(key))) {
                continue;
            }
            it.remove();
            if (store.contains(key.world(), key.x(), key.z())) {
                enqueue(key);
            }
        }
        int taken = 0;
        long snapshotsStarted = System.nanoTime();
        while (taken < settings.snapshotsPerTick() && !queue.isEmpty()
                && (taken == 0 || System.nanoTime() - snapshotsStarted < SNAPSHOT_NANOS)) {
            ChunkKey key = queue.poll();
            World world = Bukkit.getWorld(key.world());
            if (world == null || !world.isChunkLoaded(key.x(), key.z())) {
                finish(key);
                continue;
            }
            ChunkSnapshot snapshot = world.getChunkAt(key.x(), key.z()).getChunkSnapshot(false, false, false);
            int minY = world.getMinHeight();
            int maxY = world.getMaxHeight();
            taken++;
            try {
                decoder.execute(() -> decode(key, snapshot, minY, maxY));
            } catch (RejectedExecutionException e) {
                finish(key);
            }
        }
        stats.recordPumpTick(System.nanoTime() - started);
    }

    private void decode(@NotNull ChunkKey key, @NotNull ChunkSnapshot snapshot, int minY, int maxY) {
        ColumnChunk decoded = null;
        try {
            decoded = ColumnDecoder.decode(key.x(), key.z(), new SnapshotBlocks(snapshot, kinds, minY, maxY));
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to decode chunk " + key, e);
        }
        ColumnChunk result = decoded;
        if (!plugin.isEnabled()) {
            finish(key);
            return;
        }
        mainThread.execute(() -> {
            try {
                World world = Bukkit.getWorld(key.world());
                if (result != null && world != null && world.isChunkLoaded(key.x(), key.z())) {
                    store.put(key.world(), result);
                    capturedAt.put(key, System.currentTimeMillis());
                    onCaptured.captured(key.world(), key.x(), key.z());
                }
            } finally {
                finish(key);
            }
        });
    }

    private void finish(@NotNull ChunkKey key) {
        CompletableFuture<Void> waiting = pending.remove(key);
        if (waiting != null) {
            waiting.complete(null);
        }
    }
}
