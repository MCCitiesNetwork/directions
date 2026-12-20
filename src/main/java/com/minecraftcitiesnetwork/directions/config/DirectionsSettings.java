package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import com.minecraftcitiesnetwork.directions.model.Line;
import com.minecraftcitiesnetwork.directions.model.Stop;
import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** config.yml and names.yml, checked, with every stop found in its world. */
public record DirectionsSettings(double transferPenalty,
                                 double maxWalkingDistance,
                                 double stopArrivalBuffer,
                                 double nextStopNotifyDistance,
                                 double departureClearanceRadius,
                                 double coordinateArrivalRadius,
                                 @NotNull String walkingTransferPolicy,
                                 @NotNull Map<String, Component> lineDisplayNames,
                                 @NotNull Map<String, Component> stopDisplayNames,
                                 @NotNull List<Line> lines,
                                 @NotNull Map<String, Stop> stopsById,
                                 @NotNull WalkSettings walk,
                                 @NotNull DriveSettings drive) {
    public @NotNull Component displayLine(@NotNull String lineId) {
        return display(lineDisplayNames, lineId);
    }

    public @NotNull Component displayStop(@NotNull String stopId) {
        return display(stopDisplayNames, stopId);
    }

    public boolean hasNamedStopDisplay(@NotNull String regionId) {
        String key = regionId.toLowerCase(Locale.ROOT);
        return stopsById.containsKey(key) || stopDisplayNames.containsKey(key);
    }

    private static @NotNull Component display(@NotNull Map<String, Component> names, @NotNull String id) {
        String key = id.toLowerCase(Locale.ROOT);
        Component name = names.get(key);
        return name == null ? Component.text(humanize(key)) : name;
    }

    private static @NotNull String humanize(@NotNull String key) {
        StringBuilder name = new StringBuilder();
        for (String part : key.replace('-', ' ').replace('_', ' ').trim().split("\\s+")) {
            if (part.isEmpty()) {
                continue;
            }
            if (!name.isEmpty()) {
                name.append(' ');
            }
            name.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return name.toString();
    }
}
