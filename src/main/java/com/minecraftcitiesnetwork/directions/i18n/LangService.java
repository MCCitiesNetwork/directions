package com.minecraftcitiesnetwork.directions.i18n;

import com.minecraftcitiesnetwork.directions.config.ConfigLoader;
import com.minecraftcitiesnetwork.directions.navigation.Waypoint;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class LangService {
    private final JavaPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private YamlConfiguration lang;

    public LangService(@NotNull JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File folder = plugin.getDataFolder();
        if (!folder.exists()) {
            folder.mkdirs();
        }
        File langFile = new File(folder, "lang.yml");
        if (!langFile.exists()) {
            plugin.saveResource("lang.yml", false);
        }
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(langFile);
        InputStream bundled = plugin.getResource("lang.yml");
        if (bundled != null) {
            try (InputStream stream = bundled) {
                loaded.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8)));
            } catch (IOException e) {
                plugin.getLogger().warning("Could not read bundled lang.yml defaults: " + e.getMessage());
            }
        }
        this.lang = loaded;
    }

    public void reload() {
        load();
    }

    public @NotNull String raw(@NotNull String key) {
        if (lang == null) {
            load();
        }
        String value = lang.getString(key);
        return value != null ? value : "<red>Missing lang key: " + key + "</red>";
    }

    public @NotNull Component message(@NotNull String key, @NotNull TagResolver... placeholders) {
        return miniMessage.deserialize(raw(key), placeholders);
    }

    public @NotNull Component deserialize(@NotNull String template, @NotNull TagResolver... placeholders) {
        return miniMessage.deserialize(template, placeholders);
    }

    public void send(@NotNull CommandSender sender, @NotNull String key, @NotNull TagResolver... placeholders) {
        sender.sendMessage(message(key, placeholders));
    }

    /** Placeholder for names.yml display names (MiniMessage allowed). */
    public @NotNull TagResolver namedDisplay(@NotNull String key, @NotNull String value) {
        return placeholderRaw(key, value);
    }

    public @NotNull TagResolver stopName(@NotNull String key, ConfigLoader.@NotNull LoadedData data,
            @NotNull String stopId) {
        return namedDisplay(key, data.displayStop(stopId));
    }

    public @NotNull TagResolver lineNames(@NotNull String key, @NotNull String lineText) {
        return namedDisplay(key, lineText);
    }

    public @NotNull TagResolver waypointLabel(@NotNull String key, ConfigLoader.@NotNull LoadedData data,
            @NotNull Waypoint waypoint) {
        return switch (waypoint) {
            case Waypoint.Coordinates coords -> placeholder(key, coords.displayLabel(data));
            case Waypoint.Region region -> regionDestination(key, data, region.id());
        };
    }

    public @NotNull TagResolver regionDestination(@NotNull String key, ConfigLoader.@NotNull LoadedData data,
            @NotNull String regionId) {
        if (data.hasNamedStopDisplay(regionId)) {
            return namedDisplay(key, data.displayStop(regionId));
        }
        return placeholder(key, regionId);
    }

    /** Placeholder with user-supplied text escaped so it cannot inject MiniMessage tags. */
    public @NotNull TagResolver placeholder(@NotNull String key, @NotNull String value) {
        return Placeholder.parsed(key, escape(value));
    }

    /** Placeholder for trusted MiniMessage (e.g. values loaded from lang.yml). */
    public @NotNull TagResolver placeholderRaw(@NotNull String key, @NotNull String value) {
        return Placeholder.parsed(key, value);
    }

    private static @NotNull String escape(@NotNull String value) {
        return value
                .replace("\\", "\\\\")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
