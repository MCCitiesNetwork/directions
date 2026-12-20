package com.minecraftcitiesnetwork.directions.config;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** The config files a new server is given load, and say what the code falls back to without them. */
class BundledConfigTest {
    private static CommentedConfigurationNode bundled(String name) throws ConfigurateException {
        return YamlConfigurationLoader.builder().path(Path.of("src/main/resources", name)).build().load();
    }

    @Test
    void configLoadsWithoutAWarning() throws ConfigurateException {
        ConfigLoader.MainConfig config = bundled("config.yml").get(ConfigLoader.MainConfig.class);
        Assertions.assertNotNull(config);
        Assertions.assertFalse(config.lines.isEmpty());
        List<String> warnings = new ArrayList<>();
        Assertions.assertEquals(WalkSettingsParser.parse(new ConfigLoader.WalkingPathsSection(), warnings::add),
                WalkSettingsParser.parse(config.walkingPaths, warnings::add));
        Assertions.assertEquals(DriveSettingsParser.parse(new ConfigLoader.DrivingSection(), warnings::add),
                DriveSettingsParser.parse(config.driving, warnings::add));
        Assertions.assertEquals(List.of(), warnings);
    }

    @Test
    void namesLoad() throws ConfigurateException {
        ConfigLoader.NamesConfig names = bundled("names.yml").get(ConfigLoader.NamesConfig.class);
        Assertions.assertNotNull(names);
        Assertions.assertNotNull(names.stopDisplayNames);
    }
}
