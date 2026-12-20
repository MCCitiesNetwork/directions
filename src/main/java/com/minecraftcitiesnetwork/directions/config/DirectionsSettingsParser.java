package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.model.CostModel;
import com.minecraftcitiesnetwork.directions.model.Line;
import com.minecraftcitiesnetwork.directions.model.Stop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/** Checks config.yml and names.yml. What cannot work is refused; a number out of range gets its default and a warning. */
public final class DirectionsSettingsParser {
    /** The middle of a stop's region, and the name of the world it is in. */
    public record Place(@NotNull String world, double x, double z) {
    }

    private DirectionsSettingsParser() {
    }

    /**
     * @param findStop where the region with this id is, or null when no world has it
     * @throws IllegalStateException saying what in the file is wrong
     */
    public static @NotNull DirectionsSettings parse(@NotNull MainSettings main, @NotNull NamesSettings names,
            @NotNull Function<String, @Nullable Place> findStop, @NotNull Consumer<String> warn) {
        String policy = main.walkingTransferPolicy().toLowerCase(Locale.ROOT);
        if (!policy.equals("shared-mode-only") && !policy.equals("strict")) {
            throw new IllegalStateException("Invalid walking-transfer-policy. Use 'shared-mode-only' or 'strict'.");
        }
        if (main.lines().isEmpty()) {
            throw new IllegalStateException("Missing 'lines' section in config.yml");
        }
        List<Line> lines = new ArrayList<>();
        Map<String, Set<String>> stopToLines = new HashMap<>();
        main.lines().forEach((id, settings) -> {
            Line line = line(id, settings);
            lines.add(line);
            for (String stop : line.stops()) {
                stopToLines.computeIfAbsent(stop, __ -> new HashSet<>()).add(id);
            }
        });
        Map<String, Stop> stops = new HashMap<>();
        stopToLines.forEach((id, its) -> {
            Place place = findStop.apply(id);
            if (place == null) {
                throw new IllegalStateException("Stop region '" + id + "' was not found in any world.");
            }
            stops.put(id, new Stop(id, place.world(), place.x(), place.z(), its));
        });
        return new DirectionsSettings(
                notNegative("transfer-penalty", main.transferPenalty()),
                notNegative("max-walking-distance", main.maxWalkingDistance()),
                notNegative("stop-arrival-buffer", main.stopArrivalBuffer()),
                notNegative("next-stop-notify-distance", main.nextStopNotifyDistance()),
                notNegative("departure-clearance-radius", main.departureClearanceRadius()),
                notNegative("coordinate-arrival-radius", main.coordinateArrivalRadius()),
                policy,
                displayNames(names.lineDisplayNames()),
                displayNames(names.stopDisplayNames()),
                lines,
                stops,
                WalkSettingsParser.parse(main.walkingPaths(), warn),
                DriveSettingsParser.parse(main.driving(), warn));
    }

    private static double notNegative(@NotNull String key, double value) {
        if (!(value >= 0)) {
            throw new IllegalStateException(key + " must be >= 0");
        }
        return value;
    }

    private static @NotNull Line line(@NotNull String id, MainSettings.@Nullable LineSettings settings) {
        if (id.isBlank()) {
            throw new IllegalStateException("Line id cannot be blank.");
        }
        if (settings == null) {
            throw new IllegalStateException("Line '" + id + "' has no config section.");
        }
        String type = settings.type().toLowerCase(Locale.ROOT);
        if (!type.equals("bus") && !type.equals("train")) {
            throw new IllegalStateException("Line '" + id + "' has invalid type '" + type + "'. Use bus or train.");
        }
        CostModel costModel = CostModel.fromConfig(settings.costModel())
                .orElseThrow(() -> new IllegalStateException("Line '" + id + "' has invalid cost-model '"
                        + settings.costModel() + "'. Use distance or fixed."));
        List<String> stops = settings.stops().stream()
                .filter(stop -> stop != null && !stop.isBlank())
                .map(stop -> stop.toLowerCase(Locale.ROOT))
                .toList();
        if (stops.isEmpty()) {
            throw new IllegalStateException("Line '" + id + "' has no stops.");
        }
        return new Line(id, type, costModel, stops);
    }

    /** Parsed here and nowhere else: names.yml is the operator's own, and nothing a player typed reaches it. */
    private static @NotNull Map<String, Component> displayNames(@NotNull Map<String, String> source) {
        Map<String, Component> names = new HashMap<>();
        source.forEach((id, name) -> {
            if (name != null && !name.isBlank()) {
                names.put(id.toLowerCase(Locale.ROOT), MiniMessage.miniMessage().deserialize(name));
            }
        });
        return names;
    }
}
