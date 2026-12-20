package com.minecraftcitiesnetwork.directions.i18n;

import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * One line of {@code /directions debug walk}: a message and the numbers in it. It names no server type, so
 * the parts of the plugin that are tested without a server can report too.
 */
public record StatLine(@NotNull String key, @NotNull Map<String, String> values) {
}
