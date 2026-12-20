package com.minecraftcitiesnetwork.directions.config;

import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

import java.util.Map;

/** names.yml: what to call lines and stops, by id, as MiniMessage. */
@ConfigSerializable
public record NamesSettings(
        @Setting("line-display-names") Map<String, String> lineDisplayNames,
        @Setting("stop-display-names") Map<String, String> stopDisplayNames
) {
    public NamesSettings {
        lineDisplayNames = lineDisplayNames == null ? Map.of() : lineDisplayNames;
        stopDisplayNames = stopDisplayNames == null ? Map.of() : stopDisplayNames;
    }
}
