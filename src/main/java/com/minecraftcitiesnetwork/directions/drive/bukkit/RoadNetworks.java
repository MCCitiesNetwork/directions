package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.DriveCues;
import com.minecraftcitiesnetwork.directions.drive.DrivePolicy;
import com.minecraftcitiesnetwork.directions.drive.DriveReadout;
import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import com.minecraftcitiesnetwork.directions.drive.Point;
import com.minecraftcitiesnetwork.directions.walk.Bounds;
import com.minecraftcitiesnetwork.directions.drive.RoadSearch;
import com.minecraftcitiesnetwork.directions.drive.RoadPosition;
import com.minecraftcitiesnetwork.directions.drive.RoadEnd;
import com.minecraftcitiesnetwork.directions.drive.Road;
import com.minecraftcitiesnetwork.directions.drive.DirectedRoad;
import com.minecraftcitiesnetwork.directions.drive.RoadEnds;
import com.minecraftcitiesnetwork.directions.drive.RoadNetwork;
import com.minecraftcitiesnetwork.directions.drive.RoadNetworkReader;
import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.StatLine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The roads of each world, from the files {@code <world>.json} in one folder. One instance per config load. */
public final class RoadNetworks {
    /** A world's roads, and what finds where to leave them. */
    public record Roads(@NotNull RoadNetwork network, @NotNull RoadEnds ends) {
    }

    private static final int WARM_UP_SEARCHES = 300;
    private static final int WARM_UP_DRIVES = 20;
    private static final int WARM_UP_TICKS = 200;
    private static final String SUFFIX = ".json";

    private final Map<String, Roads> byWorld = new HashMap<>();
    private long slowest;

    /** Reads every road file. A bad one is reported, and its world has no roads. */
    public RoadNetworks(@NotNull Path folder, @NotNull Consumer<String> warn) {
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

    private void read(@NotNull Path file, @NotNull Consumer<String> warn) {
        String name = file.getFileName().toString();
        try (Reader in = Files.newBufferedReader(file)) {
            RoadNetwork network = RoadNetworkReader.read(in);
            byWorld.put(name.substring(0, name.length() - SUFFIX.length()), new Roads(network, new RoadEnds(network)));
        } catch (IOException | RoadNetworkReader.RoadFileException e) {
            warn.accept("roads/" + name + " was not loaded, so that world has no road guidance: " + e.getMessage());
        }
    }

    /**
     * Any thread. Searches for some routes and throws them away, so that the first player to drive after a
     * start does not wait for code the JVM has not loaded and compiled yet.
     *
     * @param say given each thing a driver would have been told
     */
    public void warmUp(BiConsumer<DriveReadout, DriveCues.@Nullable Cue> say) {
        for (Roads roads : byWorld.values()) {
            List<DirectedRoad> all = roads.network().directed();
            for (int i = 0; i < WARM_UP_SEARCHES && !all.isEmpty(); i++) {
                DirectedRoad from = all.get(i * 31 % all.size());
                Road to = all.get((i * 17 + all.size() / 2) % all.size()).road();
                RoadSearch.find(roads.network(), List.of(new RoadPosition(from, 0, 0, from.line().at(0))),
                        List.of(new RoadEnd(to, 0, 0)));
                if (i < WARM_UP_DRIVES) {
                    drive(roads.network(), from, to, say);
                }
            }
        }
    }

    private static void drive(@NotNull RoadNetwork network, @NotNull DirectedRoad from, @NotNull Road to,
            BiConsumer<DriveReadout, DriveCues.@Nullable Cue> say) {
        Point target = to.line().at(0);
        int x = (int) target.x();
        int z = (int) target.z();
        DrivePolicy policy = new DrivePolicy(network, new Bounds(x, 0, z, x, 0, z), nanos -> { });
        DriveCues cues = new DriveCues();
        policy.ends(List.of(new RoadEnd(to, 0, 0)));
        Point at = from.line().at(0);
        for (int tick = 0; tick < WARM_UP_TICKS; tick++) {
            policy.tick(tick * 50L, at);
            DriveReadout readout = DriveReadout.of(policy, DriveSettings.DEFAULTS, at, new Point(1, 0, 0), target, 0);
            DriveReadout.trail(policy, DriveSettings.DEFAULTS);
            say.accept(readout, cues.next(tick * 50L, policy, readout));
            if (policy.route() == null) {
                return;
            }
            at = policy.route().lanePoint(policy.along() + 3);
        }
    }

    /** The roads of the world with that name, or null when it has none. */
    public @Nullable Roads in(@NotNull String world) {
        return byWorld.get(world);
    }

    /** Records how long a route search took. */
    public void searched(long nanos) {
        slowest = Math.max(slowest, nanos);
    }

    /** A line for {@code /directions debug walk}. */
    public @NotNull StatLine describe(@NotNull String world) {
        Roads roads = in(world);
        return new StatLine(MessageKeys.DEBUG_ROADS, Map.of("world", world,
                "roads", String.valueOf(roads == null ? 0 : roads.network().roads().size()),
                "slowest", String.format(Locale.ROOT, "%.1f", slowest / 1e6)));
    }
}
