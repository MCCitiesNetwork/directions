package com.minecraftcitiesnetwork.directions.config;

import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Finds the settings an operator's file lacks, as it does after an upgrade that added some. */
public final class ConfigKeyGaps {
    private ConfigKeyGaps() {
    }

    /**
     * @param named top-level sections whose keys are the operator's own, such as their lines. The bundled
     *              file only has examples of those, so nothing in them is missing.
     * @return the dotted paths in {@code bundled} that {@code operator} lacks, sorted. A list is one setting.
     */
    public static @NotNull List<String> missingKeys(@NotNull ConfigurationNode bundled,
            @NotNull ConfigurationNode operator, @NotNull Set<String> named) {
        List<String> missing = new ArrayList<>();
        collect("", bundled, operator, named, missing);
        missing.sort(null);
        return missing;
    }

    private static void collect(@NotNull String path, @NotNull ConfigurationNode bundled,
            @NotNull ConfigurationNode operator, @NotNull Set<String> named, @NotNull List<String> missing) {
        if (!bundled.isMap() || named.contains(path)) {
            if (operator.virtual()) {
                missing.add(path);
            }
            return;
        }
        bundled.childrenMap().forEach((key, child) ->
                collect(path.isEmpty() ? String.valueOf(key) : path + '.' + key, child, operator.node(key), named, missing));
    }
}
