package com.minecraftcitiesnetwork.directions;

import com.minecraftcitiesnetwork.directions.command.CompassCommand;
import com.minecraftcitiesnetwork.directions.command.DirectionsCommand;
import com.minecraftcitiesnetwork.directions.command.GpsCommand;
import com.minecraftcitiesnetwork.directions.command.TripReplies;
import com.minecraftcitiesnetwork.directions.config.ConfigFiles;
import com.minecraftcitiesnetwork.directions.config.DirectionsSettings;
import com.minecraftcitiesnetwork.directions.config.DirectionsSettingsParser;
import com.minecraftcitiesnetwork.directions.drive.DriveRecordings;
import com.minecraftcitiesnetwork.directions.drive.LandVehicles;
import com.minecraftcitiesnetwork.directions.drive.bukkit.Autopilots;
import com.minecraftcitiesnetwork.directions.drive.bukkit.DriveLabel;
import com.minecraftcitiesnetwork.directions.drive.bukkit.RoadNetworks;
import com.minecraftcitiesnetwork.directions.drive.bukkit.VehiclesBridge;
import com.minecraftcitiesnetwork.directions.graph.TransitGraph;
import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.StatLine;
import com.minecraftcitiesnetwork.directions.navigation.NavigationService;
import com.minecraftcitiesnetwork.directions.navigation.TripService;
import com.minecraftcitiesnetwork.directions.resolver.Regions;
import com.minecraftcitiesnetwork.directions.walk.bukkit.CoarseBuilder;
import com.minecraftcitiesnetwork.directions.walk.bukkit.CoarseGraphs;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkSearchService;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;

public final class DirectionsPlugin extends JavaPlugin {
    private static final long MEGABYTE = 1024 * 1024;

    /** What the files hold, before it is checked against the worlds. */
    private record Files(ConfigFiles.@NotNull Loaded config, @NotNull RoadNetworks roads) {
    }

    private final AtomicReference<DirectionsData> data = new AtomicReference<>();
    /** Holds null while {@code walking-paths.enabled} is false. */
    private final AtomicReference<WalkSearchService> walkSearch = new AtomicReference<>();
    private final MessageContainer messages = new MessageContainer();
    private @Nullable ExecutorState executors;
    private @Nullable NavigationService navigation;
    private @Nullable DriveRecordings recordings;
    private @Nullable CoarseGraphs coarseGraphs;
    private @Nullable CoarseBuilder coarseBuilder;

    @Override
    public void onEnable() {
        executors = ExecutorState.create(getServer().getScheduler().getMainThreadExecutor(this), getClass().getClassLoader());
        Files files;
        DirectionsData loaded;
        try {
            // Here, and not on another thread: nothing works without them, and the server is still starting.
            files = read();
            loaded = check(files);
        } catch (IOException | IllegalStateException e) {
            getLogger().log(Level.SEVERE, "Could not load the config files, so the plugin is off: " + e.getMessage(), e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        coarseGraphs = new CoarseGraphs(this, executors.graphs(), executors.mainThread());
        coarseBuilder = new CoarseBuilder(this, coarseGraphs, messages, executors.files(), executors.build(),
                executors.mainThread());
        recordings = new DriveRecordings(getDataFolder().toPath().resolve("drives"),
                () -> data.get().settings().drive().recordAutopilot(), executors.files(), getLogger()::warning);
        boolean vehicles = getServer().getPluginManager().isPluginEnabled("Vehicles");
        navigation = new NavigationService(this, data, walkSearch,
                vehicles ? new LandVehicles<>(new VehiclesBridge(), getLogger()::warning) : null,
                vehicles ? Autopilots.find(executors.search(), recordings) : null, messages);
        apply(files, loaded);
        coarseGraphs.start();
        navigation.start();
        registerCommands(executors, navigation, coarseBuilder);
    }

    @SuppressWarnings("UnstableApiUsage")
    private void registerCommands(@NotNull ExecutorState executors, @NotNull NavigationService navigation,
            @NotNull CoarseBuilder builder) {
        TripService trips = new TripService(data, navigation);
        TripReplies replies = new TripReplies(messages, data);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(DirectionsCommand.create(trips, navigation, builder, replies, messages,
                    this::reload, this::stats, executors.mainThread()), DirectionsCommand.DESCRIPTION);
            event.registrar().register(GpsCommand.create(trips, navigation, replies, messages), GpsCommand.DESCRIPTION);
            event.registrar().register(CompassCommand.create(trips, navigation, replies, messages),
                    CompassCommand.DESCRIPTION);
        });
    }

    @Override
    public void onDisable() {
        if (navigation != null) {
            navigation.stop();
        }
        if (recordings != null) {
            recordings.finish();
        }
        stopWalking();
        if (coarseBuilder != null) {
            coarseBuilder.shutdown();
        }
        if (coarseGraphs != null) {
            coarseGraphs.stop();
        }
        if (executors != null) {
            executors.shutdown(getLogger());
        }
    }

    /**
     * Reads every file again, on another thread, and then swaps everything at once on the main thread. When one
     * of them cannot be used nothing changes. The future never fails.
     */
    private @NotNull CompletableFuture<ReloadResult> reload() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return read();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, executors.files()).<ReloadResult>thenApplyAsync(files -> {
            apply(files, check(files));
            return new ReloadResult.Reloaded();
        }, executors.mainThread()).exceptionally(error -> {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            getLogger().log(Level.SEVERE, "Reload failed, so nothing has changed: " + cause.getMessage(), cause);
            return new ReloadResult.Failed();
        });
    }

    /** Any thread. Blocks. */
    private @NotNull Files read() throws IOException {
        return new Files(new ConfigFiles(getDataFolder().toPath(), this::getResource, getLogger()::warning).load(),
                new RoadNetworks(getDataFolder().toPath().resolve("roads"), getLogger()::warning));
    }

    /** Main thread: finds the stops in their worlds. Changes nothing. */
    private @NotNull DirectionsData check(@NotNull Files files) {
        DirectionsSettings settings = DirectionsSettingsParser.parse(files.config().main(), files.config().names(),
                Regions::find, getLogger()::warning);
        TransitGraph graph = new TransitGraph(settings.stopsById().values(), settings.lines(), settings.transferPenalty(),
                settings.maxWalkingDistance(), settings.walkingTransferPolicy());
        return new DirectionsData(settings, graph, files.roads());
    }

    /** Main thread. */
    private void apply(@NotNull Files files, @NotNull DirectionsData loaded) {
        messages.load(files.config().messages());
        data.set(loaded);
        DirectionsSettings settings = loaded.settings();
        stopWalking();
        if (settings.walk().enabled()) {
            WalkSearchService service = new WalkSearchService(this, settings.walk(), coarseGraphs, executors.search(),
                    executors.link(), executors.mainThread());
            service.start();
            walkSearch.set(service);
        }
        navigation.dropGuides();
        coarseBuilder.configure(settings.walk());
        coarseGraphs.configure(settings.walk().coarse().enabled());
        CompletableFuture.runAsync(() -> warmUp(loaded.roads()), executors.files()).exceptionally(error -> {
            getLogger().log(Level.WARNING, "Could not warm up the road search", error);
            return null;
        });
        getLogger().info("Loaded " + settings.stopsById().size() + " stops and " + settings.lines().size() + " lines.");
    }

    /** Any thread. */
    private void warmUp(@NotNull RoadNetworks roads) {
        DriveLabel label = new DriveLabel(messages);
        TagResolver stop = MessageContainer.value("stop", "");
        roads.warmUp((readout, cue) -> {
            label.text(readout, stop);
            if (cue != null) {
                label.chat(cue, stop);
            }
        });
    }

    private void stopWalking() {
        WalkSearchService service = walkSearch.getAndSet(null);
        if (service != null) {
            service.shutdown();
        }
    }

    /** The lines of {@code /directions debug walk}. */
    private @NotNull List<StatLine> stats(@NotNull CommandSender sender) {
        List<StatLine> lines = new ArrayList<>();
        WalkSearchService service = walkSearch.get();
        if (service == null) {
            lines.add(new StatLine(MessageKeys.DEBUG_PATHS_DISABLED, Map.of()));
        } else {
            lines.addAll(service.stats().describe(service.cachedChunks()));
        }
        lines.addAll(coarseGraphs.describe());
        lines.add(coarseBuilder.describe());
        if (sender instanceof Player player) {
            lines.add(data.get().roads().describe(player.getWorld().getName()));
        }
        lines.addAll(navigation.describe());
        Runtime runtime = Runtime.getRuntime();
        lines.add(new StatLine(MessageKeys.DEBUG_HEAP, Map.of(
                "used", String.valueOf((runtime.totalMemory() - runtime.freeMemory()) / MEGABYTE),
                "max", String.valueOf(runtime.maxMemory() / MEGABYTE))));
        return lines;
    }
}
