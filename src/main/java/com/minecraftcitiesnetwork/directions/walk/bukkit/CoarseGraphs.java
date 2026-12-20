package com.minecraftcitiesnetwork.directions.walk.bukkit;

import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.StatLine;
import com.minecraftcitiesnetwork.directions.walk.coarse.BuildProgress;
import com.minecraftcitiesnetwork.directions.walk.coarse.CoarseGraph;
import com.minecraftcitiesnetwork.directions.walk.coarse.CoarseGraphCodec;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.logging.Level;

/**
 * The coarse graph of every world, with loading and saving. Owned by the plugin, so it outlives
 * config reloads. Main thread unless a method says otherwise.
 */
public final class CoarseGraphs implements Listener {
    private static final long SAVE_PERIOD_TICKS = 10 * 60 * 20L;
    private static final String EXTENSION = ".coarse";
    /** An unreadable graph file is moved aside under this extension, so the next save cannot overwrite it. */
    private static final String BAD_EXTENSION = ".coarse.bad";
    /** How long the plugin's disable waits for the last saves; a whole-world graph takes seconds to write. */
    private static final long STOP_WAIT_SECONDS = 60;
    private static final long SLOW_SAVE_NANOS = 1_000_000_000L;

    /** One world's graph and its save state. The monitor serialises writes of this world's file. */
    private static final class WorldGraph {
        volatile @Nullable CoarseGraph graph;
        volatile BuildProgress progress = BuildProgress.NONE;
        volatile boolean dirty;
        /** While the file is being read: a graph made meanwhile is replaced, and nothing is saved. */
        volatile boolean loading;
    }

    private final JavaPlugin plugin;
    private final File directory;
    private final Map<UUID, WorldGraph> worlds = new ConcurrentHashMap<>();
    /** One thread, so that saves of a world are in order and {@link #stop()} can wait for the last. */
    private final Executor io;
    private final Executor mainThread;
    private BukkitTask timer;
    private volatile boolean stopped;
    private boolean started;
    /** {@code walking-paths.coarse.enabled}: while false no graph is loaded or kept in memory. */
    private volatile boolean enabled = true;

    public CoarseGraphs(@NotNull JavaPlugin plugin, @NotNull Executor io, @NotNull Executor mainThread) {
        this.plugin = plugin;
        this.io = io;
        this.mainThread = mainThread;
        this.directory = new File(plugin.getDataFolder(), "walk");
    }

    /**
     * Takes {@code coarse.enabled}. Call before {@link #start()} and on every reload. Disabling saves
     * every changed world and drops all graphs from memory; enabling again loads every loaded world
     * that has no graph.
     */
    public void configure(boolean enabled) {
        boolean was = this.enabled;
        this.enabled = enabled;
        if (!started || was == enabled) {
            return;
        }
        if (enabled) {
            for (World world : Bukkit.getWorlds()) {
                loadAsync(world);
            }
            return;
        }
        worlds.forEach((id, state) -> {
            if (state.dirty) {
                saveAsync(id);
            }
        });
        // A load in flight finds its state gone and is dropped; the saves above keep their own references.
        worlds.clear();
    }

    public void start() {
        started = true;
        if (enabled) {
            for (World world : Bukkit.getWorlds()) {
                loadAsync(world);
            }
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::saveDirtyAsync, SAVE_PERIOD_TICKS, SAVE_PERIOD_TICKS);
    }

    /** Saves every changed world before returning, and waits for the saves already asked for. */
    public void stop() {
        stopped = true;
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
        HandlerList.unregisterAll(this);
        worlds.forEach((id, state) -> {
            if (state.dirty && !state.loading && state.graph != null) {
                state.dirty = false;
                write(id, state, state.graph);
            }
        });
        if (!SerialWork.drain(io, STOP_WAIT_SECONDS)) {
            plugin.getLogger().warning("Coarse graph saving did not finish within " + STOP_WAIT_SECONDS + " seconds");
        }
    }

    @EventHandler
    public void onWorldLoad(@NotNull WorldLoadEvent event) {
        if (enabled) {
            loadAsync(event.getWorld());
        }
    }

    /** Any thread. Null until loaded, or when the world has no file and nothing was captured yet. */
    public @Nullable CoarseGraph graph(@NotNull UUID world) {
        WorldGraph state = worlds.get(world);
        return state == null ? null : state.graph;
    }

    /**
     * Any thread. The graph searches may use: only once a build of the world has finished, since
     * until then unbuilt chunks would read as impassable. Null otherwise.
     */
    public @Nullable CoarseGraph graphForPlanning(@NotNull UUID world) {
        WorldGraph state = worlds.get(world);
        if (state == null || state.loading || !state.progress.done()) {
            return null;
        }
        return state.graph;
    }

    /** The world's graph, made empty on first use. Only the builder creates graphs. */
    public @NotNull CoarseGraph graphOrCreate(@NotNull UUID world) {
        WorldGraph state = state(world);
        CoarseGraph graph = state.graph;
        if (graph == null) {
            graph = new CoarseGraph();
            state.graph = graph;
        }
        return graph;
    }

    /** True while the world's graph file is being read; its graph and progress are not known yet. */
    public boolean loading(@NotNull UUID world) {
        WorldGraph state = worlds.get(world);
        return state != null && state.loading;
    }

    public @NotNull BuildProgress progress(@NotNull UUID world) {
        return state(world).progress;
    }

    public void setProgress(@NotNull UUID world, @NotNull BuildProgress progress) {
        WorldGraph state = state(world);
        state.progress = progress;
        state.dirty = true;
    }

    /** Any thread. The world's graph changed and should be saved. */
    public void markDirty(@NotNull UUID world) {
        state(world).dirty = true;
    }

    /** Copies the graph and writes it on the save thread, replacing the file only once it is complete. */
    public void saveAsync(@NotNull UUID world) {
        WorldGraph state = worlds.get(world);
        if (state == null || state.loading || state.graph == null || stopped) {
            return;
        }
        CoarseGraph graph = state.graph;
        state.dirty = false;
        io.execute(() -> write(world, state, graph));
    }

    /** One line per loaded world. */
    public @NotNull List<StatLine> describe() {
        List<StatLine> lines = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            WorldGraph state = worlds.get(world.getUID());
            CoarseGraph graph = state == null ? null : state.graph;
            if (graph == null) {
                lines.add(new StatLine(MessageKeys.DEBUG_GRAPH_NONE, Map.of("world", world.getName())));
                continue;
            }
            BuildProgress progress = state.progress;
            String key = progress.done() ? MessageKeys.DEBUG_GRAPH_DONE
                    : progress.row() < 0 ? MessageKeys.DEBUG_GRAPH_NOT_STARTED : MessageKeys.DEBUG_GRAPH_BUILDING;
            lines.add(new StatLine(key, Map.of("world", world.getName(), "nodes", String.valueOf(graph.size()),
                    "chunks", String.valueOf(graph.chunkCount()), "row", String.valueOf(progress.row()),
                    "region", progress.regionX() + "," + progress.regionZ())));
        }
        return lines;
    }

    private @NotNull WorldGraph state(@NotNull UUID world) {
        return worlds.computeIfAbsent(world, id -> new WorldGraph());
    }

    private void saveDirtyAsync() {
        worlds.forEach((id, state) -> {
            if (state.dirty) {
                saveAsync(id);
            }
        });
    }

    private void loadAsync(@NotNull World world) {
        UUID id = world.getUID();
        WorldGraph state = state(id);
        if (state.loading || state.graph != null) {
            return;
        }
        state.loading = true;
        io.execute(() -> {
            Path file = file(id);
            CoarseGraphCodec.Loaded loaded = Files.exists(file) ? read(id, file) : null;
            if (stopped || !plugin.isEnabled()) {
                return;
            }
            try {
                mainThread.execute(() -> {
                    state.loading = false;
                    // Disabled meanwhile: configure(false) dropped this state, and the graph with it.
                    if (loaded != null && worlds.get(id) == state) {
                        state.graph = loaded.graph();
                        state.progress = loaded.progress();
                        state.dirty = false;
                    }
                });
            } catch (IllegalPluginAccessException e) {
                // Disabled between the check and the hand-off.
            }
        });
    }

    /** Save thread. Null after logging a warning when the file cannot be read. */
    private @Nullable CoarseGraphCodec.Loaded read(@NotNull UUID world, @NotNull Path file) {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            CoarseGraphCodec.Loaded loaded = CoarseGraphCodec.read(in);
            if (!loaded.world().equals(world)) {
                throw new IOException("the file belongs to world " + loaded.world());
            }
            return loaded;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("Could not read coarse graph " + file + ": " + e + "; "
                    + moveAside(world, file) + "; the world runs without a graph until it is rebuilt");
            return null;
        }
    }

    /** Save thread. Moves an unreadable file out of the way of the next save; says what happened. */
    private @NotNull String moveAside(@NotNull UUID world, @NotNull Path file) {
        Path bad = new File(directory, world + BAD_EXTENSION).toPath();
        try {
            Files.move(file, bad, StandardCopyOption.REPLACE_EXISTING);
            return "moved it to " + bad.getFileName();
        } catch (IOException e) {
            return "could not move it aside (" + e + "), so the next save will replace it";
        }
    }

    /** Any thread; writes of one world never overlap. On failure the world is marked changed again. */
    private void write(@NotNull UUID world, @NotNull WorldGraph state, @NotNull CoarseGraph graph) {
        synchronized (state) {
            Path target = file(world);
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            long started = System.nanoTime();
            try {
                // Progress read before the nodes, so it never claims rows whose nodes the copy lacks.
                BuildProgress progress = state.progress;
                CoarseGraph copy = CoarseGraph.of(graph.snapshot());
                Files.createDirectories(directory.toPath());
                try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(tmp))) {
                    CoarseGraphCodec.write(world, copy, progress, out);
                }
                try {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                long nanos = System.nanoTime() - started;
                if (nanos > SLOW_SAVE_NANOS) {
                    plugin.getLogger().info(String.format(Locale.ROOT,
                            "Saved coarse graph %s: %d nodes in %d chunks, %d KB, in %.1f s", target.getFileName(),
                            copy.size(), copy.chunkCount(), Files.size(target) / 1024, nanos / 1e9));
                }
            } catch (IOException | RuntimeException e) {
                state.dirty = true;
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // The next save overwrites it.
                }
                plugin.getLogger().log(Level.WARNING, "Could not save coarse graph " + target, e);
            }
        }
    }

    private @NotNull Path file(@NotNull UUID world) {
        return new File(directory, world + EXTENSION).toPath();
    }
}
