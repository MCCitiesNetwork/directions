package com.minecraftcitiesnetwork.directions;

import com.minecraftcitiesnetwork.directions.config.DirectionsSettings;
import com.minecraftcitiesnetwork.directions.drive.bukkit.RoadNetworks;
import com.minecraftcitiesnetwork.directions.graph.TransitGraph;
import org.jetbrains.annotations.NotNull;

/**
 * Everything read from files. The plugin holds one reference to it and hands that out, and a reload swaps what
 * it refers to, so read through the reference each time and keep none of this in a field.
 */
public record DirectionsData(@NotNull DirectionsSettings settings, @NotNull TransitGraph graph,
                             @NotNull RoadNetworks roads) {
}
