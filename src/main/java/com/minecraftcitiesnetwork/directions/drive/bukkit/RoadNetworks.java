package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.RoadEnds;
import com.minecraftcitiesnetwork.directions.drive.RoadNetwork;
import com.minecraftcitiesnetwork.directions.drive.RoadNetworkReader;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** The roads of each world, from the files {@code <world>.json} in one folder. One instance per config load. */
public final class RoadNetworks {
    /** A world's roads, and what finds where to leave them. */
    public record Roads(RoadNetwork network, RoadEnds ends) {
    }

    private static final String SUFFIX = ".json";

    private final Map<String, Roads> byWorld = new HashMap<>();
    private long slowest;

    /** Reads every road file. A bad one is reported, and its world has no roads. */
    public RoadNetworks(Path folder, Consumer<String> warn) {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*" + SUFFIX)) {
            for (Path file : files) {
                read(file, warn);
            }
        } catch (IOException e) {
            warn.accept("Could not list " + folder + ": " + e.getMessage());
        }
    }

    private void read(Path file, Consumer<String> warn) {
        String name = file.getFileName().toString();
        try (Reader in = Files.newBufferedReader(file)) {
            RoadNetwork network = RoadNetworkReader.read(in);
            byWorld.put(name.substring(0, name.length() - SUFFIX.length()), new Roads(network, new RoadEnds(network)));
        } catch (IOException | RoadNetworkReader.RoadFileException e) {
            warn.accept("roads/" + name + " was not loaded, so that world has no road guidance: " + e.getMessage());
        }
    }

    /** The roads of the world with that name, or null when it has none. */
    public @Nullable Roads in(String world) {
        return byWorld.get(world);
    }

    /** Records how long a route search took. */
    public void searched(long nanos) {
        slowest = Math.max(slowest, nanos);
    }

    /** A line for {@code /directions debug walk}. */
    public String describe(String world) {
        Roads roads = in(world);
        return String.format(Locale.ROOT, "Roads in %s: %d, slowest route search %.1f ms", world,
                roads == null ? 0 : roads.network().roads().size(), slowest / 1e6);
    }
}
