package com.minecraftcitiesnetwork.directions.command;

import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class PermissionsTest {
    @Test
    void thoseCheckedAreThoseDeclared() throws Exception {
        ConfigurationNode declared = YamlConfigurationLoader.builder()
                .path(Path.of("src/main/resources/paper-plugin.yml")).build().load().node("permissions");
        Set<String> names = new TreeSet<>();
        declared.childrenMap().forEach((name, permission) -> {
            names.add(name.toString());
            Assertions.assertNotNull(permission.node("description").getString(), name.toString());
            Assertions.assertFalse(permission.node("default").virtual(), name.toString());
        });
        Assertions.assertEquals(new TreeSet<>(Set.of(DirectionsCommand.PERMISSION, DirectionsCommand.RELOAD_PERMISSION,
                DirectionsCommand.DEBUG_PERMISSION, DirectionsCommand.WALK_BUILD_PERMISSION, GpsCommand.PERMISSION,
                GpsCommand.AUTOPILOT_PERMISSION, CompassCommand.PERMISSION)), names);
    }
}
