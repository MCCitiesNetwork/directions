package com.minecraftcitiesnetwork.directions;

import com.minecraftcitiesnetwork.directions.command.DirectionsCommand;
import com.minecraftcitiesnetwork.directions.command.DirectionsBrigadierRegistrar;
import com.minecraftcitiesnetwork.directions.command.CompassCommand;
import com.minecraftcitiesnetwork.directions.command.CompassBrigadierRegistrar;
import com.minecraftcitiesnetwork.directions.command.GpsCommand;
import com.minecraftcitiesnetwork.directions.command.GpsBrigadierRegistrar;
import com.minecraftcitiesnetwork.directions.config.ConfigLoader;
import com.minecraftcitiesnetwork.directions.drive.LandVehicles;
import com.minecraftcitiesnetwork.directions.drive.bukkit.Autopilots;
import com.minecraftcitiesnetwork.directions.drive.bukkit.DriveLabel;
import com.minecraftcitiesnetwork.directions.drive.bukkit.RoadNetworks;
import com.minecraftcitiesnetwork.directions.drive.bukkit.VehiclesBridge;
import com.minecraftcitiesnetwork.directions.graph.TransitGraph;
import com.minecraftcitiesnetwork.directions.i18n.LangService;
import com.minecraftcitiesnetwork.directions.navigation.NavigationService;
import com.minecraftcitiesnetwork.directions.walk.bukkit.CoarseBuilder;
import com.minecraftcitiesnetwork.directions.walk.bukkit.CoarseGraphs;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkSearchService;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class DirectionsPlugin extends JavaPlugin {
    private ConfigLoader.LoadedData loadedData;
    private TransitGraph transitGraph;
    private NavigationService navigationService;
    private WalkSearchService walkService;
    private CoarseGraphs coarseGraphs;
    private CoarseBuilder coarseBuilder;
    private LangService lang;
    private RoadNetworks roadNetworks;
    private @Nullable LandVehicles<Player> landVehicles;
    private @Nullable Autopilots autopilots;

    @Override
    public void onEnable() {
        this.lang = new LangService(this);
        this.lang.load();
        this.coarseGraphs = new CoarseGraphs(this);
        this.coarseBuilder = new CoarseBuilder(this, coarseGraphs, lang);
        if (getServer().getPluginManager().isPluginEnabled("Vehicles")) {
            this.landVehicles = new LandVehicles<>(new VehiclesBridge(), getLogger()::warning);
            this.autopilots = Autopilots.find();
        }
        reloadDirectionsData();
        this.coarseGraphs.start();
        this.navigationService = new NavigationService(this);
        this.navigationService.start();

        DirectionsCommand command = new DirectionsCommand(this);
        new DirectionsBrigadierRegistrar(this, command).register();
        GpsCommand gpsCommand = new GpsCommand(this);
        new GpsBrigadierRegistrar(this, gpsCommand).register();
        CompassCommand compassCommand = new CompassCommand(this, command);
        new CompassBrigadierRegistrar(this, compassCommand).register();
    }

    @Override
    public void onDisable() {
        if (navigationService != null) {
            navigationService.stop();
        }
        stopWalking();
        if (coarseBuilder != null) {
            coarseBuilder.shutdown();
        }
        if (coarseGraphs != null) {
            coarseGraphs.stop();
        }
    }

    public void reloadDirectionsData() {
        ConfigLoader loader = new ConfigLoader(this);
        this.loadedData = loader.loadAndValidate();
        this.lang.reload();
        this.transitGraph = new TransitGraph(
                loadedData.stopsById().values(),
                loadedData.lines(),
                loadedData.transferPenalty(),
                loadedData.maxWalkingDistance(),
                loadedData.walkingTransferPolicy()
        );
        this.roadNetworks = new RoadNetworks(getDataFolder().toPath().resolve("roads"), getLogger()::warning);
        getServer().getScheduler().runTaskAsynchronously(this, this::warmUp);
        restartWalking();
        if (navigationService != null) {
            navigationService.dropGuides();
        }
        coarseBuilder.configure(loadedData.walk());
        coarseGraphs.configure(loadedData.walk().coarse().enabled());
        getLogger().info("Loaded " + loadedData.stopsById().size() + " stops and " + loadedData.lines().size() + " lines.");
    }

    /** Any thread. */
    private void warmUp() {
        DriveLabel label = new DriveLabel(lang);
        TagResolver stop = lang.placeholder("stop", "");
        roadNetworks.warmUp((readout, cue) -> {
            label.text(readout, stop);
            if (cue != null) {
                label.chat(cue, stop);
            }
        });
    }

    private void restartWalking() {
        stopWalking();
        if (loadedData.walk().enabled()) {
            walkService = new WalkSearchService(this, loadedData.walk(), coarseGraphs);
            walkService.start();
        }
    }

    private void stopWalking() {
        if (walkService != null) {
            walkService.shutdown();
            walkService = null;
        }
    }

    public ConfigLoader.@NotNull LoadedData loadedData() {
        return loadedData;
    }

    public @NotNull TransitGraph transitGraph() {
        return transitGraph;
    }

    public @NotNull NavigationService navigationService() {
        return navigationService;
    }

    /** Null when {@code walking-paths.enabled} is false. */
    public @Nullable WalkSearchService walkService() {
        return walkService;
    }

    public @NotNull RoadNetworks roadNetworks() {
        return roadNetworks;
    }

    /** Null without the Vehicles plugin. */
    public @Nullable LandVehicles<Player> landVehicles() {
        return landVehicles;
    }

    /** Null without the Vehicles plugin, or with a version that has no autopilots. */
    public @Nullable Autopilots autopilots() {
        return autopilots;
    }

    public @NotNull CoarseBuilder coarseBuilder() {
        return coarseBuilder;
    }

    public @NotNull CoarseGraphs coarseGraphs() {
        return coarseGraphs;
    }

    public @NotNull LangService lang() {
        return lang;
    }
}
