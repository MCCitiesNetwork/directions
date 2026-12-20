package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Reads the operator's files. A file is only ever written when there is none: after that it is theirs, and what
 * a new version adds is in {@code defaults/}. Blocks, so not for the main thread while the server runs.
 */
public final class ConfigFiles {
    /** Every file, read and mapped but not yet checked against the worlds. */
    public record Loaded(@NotNull MainSettings main, @NotNull NamesSettings names, @NotNull ConfigurationNode messages) {
    }

    private static final String MAIN = "config.yml";
    private static final String NAMES = "names.yml";
    private static final String MESSAGES = "messages.yml";
    /** What messages.yml was called before 3.0. */
    private static final String OLD_MESSAGES = "lang.yml";
    private static final String OLD_ARROW_LABEL = "arrow-label-format";
    private static final String OLD_GPS_ARROW_LABEL = "gps-arrow-label-format";

    private final Path folder;
    private final Function<String, @Nullable InputStream> bundled;
    private final Consumer<String> warn;

    /**
     * @param folder  the plugin's data folder
     * @param bundled opens a file in the jar, or gives null when it has none of that name
     */
    public ConfigFiles(@NotNull Path folder, @NotNull Function<String, @Nullable InputStream> bundled,
            @NotNull Consumer<String> warn) {
        this.folder = folder;
        this.bundled = bundled;
        this.warn = warn;
    }

    /** @throws IOException when a file cannot be read or is not valid, with nothing changed but missing files */
    public @NotNull Loaded load() throws IOException {
        ConfigurationNode main = read(MAIN);
        warnOfGaps(MAIN, main, Set.of("lines"));
        ConfigurationNode names = read(NAMES);
        warnOfGaps(NAMES, names, Set.of("line-display-names", "stop-display-names"));
        return new Loaded(map(MAIN, main, MainSettings.class), map(NAMES, names, NamesSettings.class), messages(main));
    }

    /** The operator's messages, with the bundled one for each they lack. */
    private @NotNull ConfigurationNode messages(@NotNull ConfigurationNode main) throws IOException {
        Path old = folder.resolve(OLD_MESSAGES);
        if (Files.notExists(folder.resolve(MESSAGES)) && Files.exists(old)) {
            Files.copy(old, folder.resolve(MESSAGES));
            warn.accept(OLD_MESSAGES + " is now called " + MESSAGES + ". Your messages were copied to it, and "
                    + OLD_MESSAGES + " is no longer read.");
        }
        ConfigurationNode messages = read(MESSAGES);
        carryOver(main, OLD_ARROW_LABEL, messages, MessageKeys.NAVIGATION_ARROW_LABEL);
        carryOver(main, OLD_GPS_ARROW_LABEL, messages, MessageKeys.NAVIGATION_GPS_ARROW_LABEL);
        messages.mergeFrom(parse(folder.resolve("defaults").resolve(MESSAGES)));
        return messages;
    }

    /** The arrow's labels were in config.yml before 3.0. One there still counts until messages.yml has it. */
    private void carryOver(@NotNull ConfigurationNode main, @NotNull String oldKey, @NotNull ConfigurationNode messages,
            @NotNull String key) throws IOException {
        String label = main.node(oldKey).getString();
        if (label == null) {
            return;
        }
        ConfigurationNode now = messages.node((Object[]) key.split("\\."));
        if (now.virtual() && !label.isBlank()) {
            now.set(label);
        }
        warn.accept(oldKey + " in " + MAIN + " is now " + key + " in " + MESSAGES + ". Move it there.");
    }

    private void warnOfGaps(@NotNull String name, @NotNull ConfigurationNode operator, @NotNull Set<String> named)
            throws IOException {
        List<String> missing = ConfigKeyGaps.missingKeys(parse(folder.resolve("defaults").resolve(name)), operator, named);
        if (!missing.isEmpty()) {
            warn.accept(name + " lacks these settings, so their defaults are used: " + String.join(", ", missing)
                    + ". See defaults/" + name + ".");
        }
    }

    /** Writes the copy in {@code defaults/}, and the operator's own file if they have none, and reads theirs. */
    private @NotNull CommentedConfigurationNode read(@NotNull String name) throws IOException {
        Path reference = folder.resolve("defaults").resolve(name);
        Path live = folder.resolve(name);
        Files.createDirectories(reference.getParent());
        try (InputStream in = bundled.apply(name)) {
            if (in == null) {
                throw new IOException("No " + name + " in the jar");
            }
            byte[] bytes = in.readAllBytes();
            Files.write(reference, bytes);
            if (Files.notExists(live)) {
                Files.write(live, bytes);
            }
        }
        return parse(live);
    }

    private static @NotNull CommentedConfigurationNode parse(@NotNull Path file) throws IOException {
        try {
            return yaml().path(file).build().load();
        } catch (ConfigurateException e) {
            // Its own message names neither the file nor the line; the parser's, which caused it, has the line.
            throw new IOException(file.getFileName() + " cannot be read: "
                    + (e.getCause() == null ? e : e.getCause()).getMessage(), e);
        }
    }

    /** A section left out is null, and not one with every value missing, so that it gets its own defaults. */
    static YamlConfigurationLoader.@NotNull Builder yaml() {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK)
                .defaultOptions(options -> options.implicitInitialization(false));
    }

    private static <T> @NotNull T map(@NotNull String name, @NotNull ConfigurationNode node, @NotNull Class<T> type)
            throws IOException {
        T mapped;
        try {
            mapped = node.get(type);
        } catch (ConfigurateException e) {
            throw new IOException(name + " cannot be used: " + e.getMessage(), e);
        }
        if (mapped == null) {
            throw new IOException(name + " is empty");
        }
        return mapped;
    }
}
