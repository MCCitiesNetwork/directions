package com.minecraftcitiesnetwork.directions.config;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.minecraftcitiesnetwork.directions.model.CostModel;
import com.minecraftcitiesnetwork.directions.model.Line;
import com.minecraftcitiesnetwork.directions.model.Stop;
import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ConfigLoader {
    private final JavaPlugin plugin;

    public ConfigLoader(@NotNull JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public @NotNull LoadedData loadAndValidate() {
        Path configPath = plugin.getDataFolder().toPath().resolve("config.yml");
        Path namesPath = plugin.getDataFolder().toPath().resolve("names.yml");
        if (!configPath.toFile().exists()) {
            plugin.saveResource("config.yml", false);
        }
        if (!namesPath.toFile().exists()) {
            plugin.saveResource("names.yml", false);
        }

        try {
            MainConfig root = requireConfig(loadYaml(configPath), MainConfig.class, "config.yml");
            NamesConfig namesRoot = requireConfig(loadYaml(namesPath), NamesConfig.class, "names.yml");
            double transferPenalty = root.transferPenalty;
            double maxWalkingDistance = root.maxWalkingDistance;
            double stopArrivalBuffer = root.stopArrivalBuffer;
            double nextStopNotifyDistance = root.nextStopNotifyDistance;
            double departureClearanceRadius = root.departureClearanceRadius;
            double coordinateArrivalRadius = root.coordinateArrivalRadius;
            String arrowLabelFormat = root.arrowLabelFormat;
            if (arrowLabelFormat == null || arrowLabelFormat.isBlank()) {
                arrowLabelFormat = MainConfig.ARROW_LABEL_FORMAT;
            }
            String gpsArrowLabelFormat = root.gpsArrowLabelFormat;
            if (gpsArrowLabelFormat == null || gpsArrowLabelFormat.isBlank()) {
                gpsArrowLabelFormat = MainConfig.GPS_ARROW_LABEL_FORMAT;
            }
            if (transferPenalty < 0) {
                throw new IllegalStateException("transfer-penalty must be >= 0");
            }
            if (maxWalkingDistance < 0) {
                throw new IllegalStateException("max-walking-distance must be >= 0");
            }
            if (stopArrivalBuffer < 0) {
                throw new IllegalStateException("stop-arrival-buffer must be >= 0");
            }
            if (nextStopNotifyDistance < 0) {
                throw new IllegalStateException("next-stop-notify-distance must be >= 0");
            }
            if (departureClearanceRadius < 0) {
                throw new IllegalStateException("departure-clearance-radius must be >= 0");
            }
            if (coordinateArrivalRadius < 0) {
                throw new IllegalStateException("coordinate-arrival-radius must be >= 0");
            }
            String walkingTransferPolicy = root.walkingTransferPolicy;
            if (walkingTransferPolicy == null || walkingTransferPolicy.isBlank()) {
                walkingTransferPolicy = "shared-mode-only";
            }
            walkingTransferPolicy = walkingTransferPolicy.toLowerCase(Locale.ROOT);
            if (!walkingTransferPolicy.equals("shared-mode-only") && !walkingTransferPolicy.equals("strict")) {
                throw new IllegalStateException("Invalid walking-transfer-policy. Use 'shared-mode-only' or 'strict'.");
            }
            WalkSettings walk = WalkSettingsParser.parse(
                    root.walkingPaths == null ? new WalkingPathsSection() : root.walkingPaths,
                    message -> plugin.getLogger().warning(message));
            Map<String, String> lineDisplayNames = readDisplayNameMap(namesRoot.lineDisplayNames);
            Map<String, String> stopDisplayNames = readDisplayNameMap(namesRoot.stopDisplayNames);

            if (root.lines == null || root.lines.isEmpty()) {
                throw new IllegalStateException("Missing 'lines' section in config.yml");
            }

            List<Line> lines = new ArrayList<>();
            Map<String, Set<String>> stopToLines = new HashMap<>();
            Set<String> allStopIds = new HashSet<>();

            for (Map.Entry<String, LineSection> lineEntry : root.lines.entrySet()) {
                String lineId = lineEntry.getKey();
                LineSection lineSection = lineEntry.getValue();
                if (lineId == null || lineId.isBlank()) {
                    throw new IllegalStateException("Line id cannot be blank.");
                }
                if (lineSection == null) {
                    throw new IllegalStateException("Line '" + lineId + "' has no config section.");
                }
                String type = (lineSection.type == null ? "bus" : lineSection.type).toLowerCase(Locale.ROOT);
                if (!type.equals("bus") && !type.equals("train")) {
                    throw new IllegalStateException("Line '" + lineId + "' has invalid type '" + type + "'. Use bus or train.");
                }
                CostModel costModel = CostModel.fromConfig(lineSection.costModel)
                        .orElseThrow(() -> new IllegalStateException("Line '" + lineId
                                + "' has invalid cost-model '" + lineSection.costModel + "'. Use distance or fixed."));

                List<String> stops = new ArrayList<>();
                for (String stop : lineSection.stops == null ? List.<String>of() : lineSection.stops) {
                    if (stop != null && !stop.isBlank()) {
                        stops.add(stop.toLowerCase(Locale.ROOT));
                    }
                }

                if (stops.isEmpty()) {
                    throw new IllegalStateException("Line '" + lineId + "' has no stops.");
                }

                lines.add(new Line(lineId, type, costModel, List.copyOf(stops)));
                for (String stop : stops) {
                    allStopIds.add(stop);
                    stopToLines.computeIfAbsent(stop, __ -> new HashSet<>()).add(lineId);
                }
            }

            Map<String, Stop> stops = new HashMap<>();
            for (String stopId : allStopIds) {
                Stop stop = findStopAcrossWorlds(stopId, stopToLines.getOrDefault(stopId, Set.of()));
                if (stop == null) {
                    throw new IllegalStateException("Stop region '" + stopId + "' was not found in any world.");
                }
                stops.put(stopId, stop);
            }

            return new LoadedData(
                    transferPenalty,
                    maxWalkingDistance,
                    stopArrivalBuffer,
                    nextStopNotifyDistance,
                    departureClearanceRadius,
                    coordinateArrivalRadius,
                    arrowLabelFormat,
                    gpsArrowLabelFormat,
                    walkingTransferPolicy,
                    lineDisplayNames,
                    stopDisplayNames,
                    lines,
                    stops,
                    walk,
                    DriveSettingsParser.parse(root.driving == null ? new DrivingSection() : root.driving,
                            message -> plugin.getLogger().warning(message)));
        } catch (ConfigurateException e) {
            throw new IllegalStateException("Failed to load config.yml with Configurate", e);
        }
    }

    private static @NotNull CommentedConfigurationNode loadYaml(@NotNull Path path) throws ConfigurateException {
        return YamlConfigurationLoader.builder()
                .path(path)
                .nodeStyle(NodeStyle.BLOCK)
                .build()
                .load();
    }

    private static <T> @NotNull T requireConfig(@NotNull CommentedConfigurationNode node, @NotNull Class<T> clazz,
            @NotNull String fileName) throws ConfigurateException {
        T mapped = node.get(clazz);
        if (mapped == null) {
            throw new IllegalStateException("Failed to map " + fileName + " to " + clazz.getSimpleName());
        }
        return mapped;
    }

    private static @NotNull Map<String, String> readDisplayNameMap(@Nullable Map<String, String> source) {
        Map<String, String> out = new HashMap<>();
        if (source == null || source.isEmpty()) {
            return out;
        }
        for (Map.Entry<String, String> entry : source.entrySet()) {
            String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase(Locale.ROOT);
            String value = entry.getValue();
            if (value != null && !value.isBlank()) {
                out.put(key, value);
            }
        }
        return out;
    }

    private @Nullable Stop findStopAcrossWorlds(@NotNull String stopId, @NotNull Set<String> lines) {
        for (World world : Bukkit.getWorlds()) {
            RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                    .get(BukkitAdapter.adapt(world));
            if (manager == null) {
                continue;
            }
            ProtectedRegion region = manager.getRegion(stopId);
            if (region == null) {
                continue;
            }
            BlockVector3 min = region.getMinimumPoint();
            BlockVector3 max = region.getMaximumPoint();
            double cx = (min.x() + max.x()) / 2.0;
            double cz = (min.z() + max.z()) / 2.0;
            return new Stop(stopId, world.getName(), cx, cz, lines);
        }
        return null;
    }

    public record LoadedData(double transferPenalty,
                             double maxWalkingDistance,
                             double stopArrivalBuffer,
                             double nextStopNotifyDistance,
                             double departureClearanceRadius,
                             double coordinateArrivalRadius,
                             @NotNull String arrowLabelFormat,
                             @NotNull String gpsArrowLabelFormat,
                             @NotNull String walkingTransferPolicy,
                             @NotNull Map<String, String> lineDisplayNames,
                             @NotNull Map<String, String> stopDisplayNames,
                             @NotNull List<Line> lines,
                             @NotNull Map<String, Stop> stopsById,
                             @NotNull WalkSettings walk,
                             @NotNull DriveSettings drive) {
        public @NotNull String displayLine(@NotNull String lineId) {
            String key = lineId.toLowerCase(Locale.ROOT);
            return lineDisplayNames.getOrDefault(key, humanize(key));
        }

        public @NotNull String displayStop(@NotNull String stopId) {
            String key = stopId.toLowerCase(Locale.ROOT);
            return stopDisplayNames.getOrDefault(key, humanize(key));
        }

        public boolean hasNamedStopDisplay(@NotNull String regionId) {
            String key = regionId.toLowerCase(Locale.ROOT);
            return stopsById.containsKey(key) || stopDisplayNames.containsKey(key);
        }

        private static @NotNull String humanize(@NotNull String key) {
            String[] parts = key.replace('-', ' ').replace('_', ' ').trim().split("\\s+");
            StringBuilder sb = new StringBuilder();
            for (String part : parts) {
                if (part.isEmpty()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(Character.toUpperCase(part.charAt(0)));
                if (part.length() > 1) {
                    sb.append(part.substring(1));
                }
            }
            return sb.toString();
        }
    }

    @ConfigSerializable
    public static final class MainConfig {
        @Setting("transfer-penalty")
        public double transferPenalty = 50.0;
        @Setting("max-walking-distance")
        public double maxWalkingDistance = 150.0;
        @Setting("stop-arrival-buffer")
        public double stopArrivalBuffer = 5.0;
        @Setting("next-stop-notify-distance")
        public double nextStopNotifyDistance = 15.0;
        @Setting("departure-clearance-radius")
        public double departureClearanceRadius = 5.0;
        @Setting("coordinate-arrival-radius")
        public double coordinateArrivalRadius = 5.0;
        static final String ARROW_LABEL_FORMAT = "Next: <stop><newline><approx><remaining>m";
        static final String GPS_ARROW_LABEL_FORMAT = "Destination: <stop><newline><approx><remaining>m";

        @Setting("arrow-label-format")
        public String arrowLabelFormat = ARROW_LABEL_FORMAT;
        @Setting("gps-arrow-label-format")
        public String gpsArrowLabelFormat = GPS_ARROW_LABEL_FORMAT;
        @Setting("walking-transfer-policy")
        public String walkingTransferPolicy = "shared-mode-only";
        @Setting("lines")
        public Map<String, LineSection> lines = Collections.emptyMap();
        @Setting("walking-paths")
        public WalkingPathsSection walkingPaths = new WalkingPathsSection();
        @Setting("driving")
        public DrivingSection driving = new DrivingSection();
    }

    @ConfigSerializable
    public static final class NamesConfig {
        @Setting("line-display-names")
        public Map<String, String> lineDisplayNames = Collections.emptyMap();
        @Setting("stop-display-names")
        public Map<String, String> stopDisplayNames = Collections.emptyMap();
    }

    @ConfigSerializable
    public static final class LineSection {
        @Setting("type")
        public String type = "bus";
        @Setting("cost-model")
        public String costModel = "distance";
        @Setting("stops")
        public List<String> stops = Collections.emptyList();
    }

    @ConfigSerializable
    public static final class DrivingSection {
        @Setting("enabled")
        public boolean enabled = DriveSettings.DEFAULTS.enabled();
        @Setting("turn-warning-seconds")
        public int turnWarningSeconds = DriveSettings.DEFAULTS.turnWarningSeconds();
        @Setting("trail-seconds")
        public int trailSeconds = DriveSettings.DEFAULTS.trailSeconds();
        @Setting("chat")
        public boolean chat = DriveSettings.DEFAULTS.chat();
        @Setting("particles")
        public DriveParticlesSection particles = new DriveParticlesSection();
    }

    @ConfigSerializable
    public static final class DriveParticlesSection {
        @Setting("trail")
        public ParticleSection trail = ParticleSection.of("DUST", "#00E5FF", 2.5);
        @Setting("turn")
        public ParticleSection turn = ParticleSection.of("DUST", "#FFB000", 3.0);
    }

    @ConfigSerializable
    public static final class WalkingPathsSection {
        @Setting("enabled")
        public boolean enabled = true;
        @Setting("window-radius")
        public int windowRadius = 80;
        @Setting("time-budget-ms")
        public long timeBudgetMs = 50;
        @Setting("max-expansions")
        public int maxExpansions = 200_000;
        @Setting("snapshots-per-tick")
        public int snapshotsPerTick = 6;
        @Setting("capture-wait-ms")
        public long captureWaitMs = 1500;
        @Setting("cache-max-chunks")
        public int cacheMaxChunks = 4096;
        @Setting("max-drop")
        public int maxDrop = 3;
        @Setting("water-cost")
        public double waterCost = 2.5;
        @Setting("climb-cost")
        public double climbCost = 2.0;
        @Setting("door-cost")
        public double doorCost = 1.5;
        @Setting("extend-distance")
        public double extendDistance = 48;
        @Setting("off-route-distance")
        public double offRouteDistance = 6;
        @Setting("replan-cooldown-ms")
        public long replanCooldownMs = 2000;
        @Setting("trail-length")
        public int trailLength = 40;
        @Setting("trail-refresh-ticks")
        public int trailRefreshTicks = 10;
        @Setting("pulse-step")
        public int pulseStep = 4;
        @Setting("arrow-look-ahead")
        public double arrowLookAhead = 6;
        @Setting("particles")
        public ParticlesSection particles = new ParticlesSection();
        @Setting("coarse")
        public CoarseSection coarse = new CoarseSection();
    }

    @ConfigSerializable
    public static final class CoarseSection {
        @Setting("enabled")
        public boolean enabled = true;
        @Setting("build-chunks-per-tick")
        public int buildChunksPerTick = 4;
        @Setting("max-expansions")
        public int maxExpansions = 50_000;
    }

    @ConfigSerializable
    public static final class ParticlesSection {
        @Setting("trail")
        public ParticleSection trail = ParticleSection.of("DUST", "#00E5FF", 1.8);
        @Setting("pulse")
        public ParticleSection pulse = ParticleSection.of("DUST", "#FFFFFF", 2.8);
        @Setting("end")
        public ParticleSection end = ParticleSection.of("HAPPY_VILLAGER", "", 1.0);
    }

    @ConfigSerializable
    public static final class ParticleSection {
        @Setting("type")
        public String type = "DUST";
        @Setting("color")
        public String color = "";
        @Setting("size")
        public double size = 1.0;

        static @NotNull ParticleSection of(@NotNull String type, @NotNull String color, double size) {
            ParticleSection section = new ParticleSection();
            section.type = type;
            section.color = color;
            section.size = size;
            return section;
        }
    }
}
