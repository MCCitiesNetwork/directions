package com.minecraftcitiesnetwork.directions.i18n;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** The keys written in the code and those in the bundled lang.yml are the same. DriveTextTest has the driving ones. */
class LangKeysTest {
    private static final Pattern KEY = Pattern.compile("\"((?:command|gps|compass|errors|directions|navigation|walk)\\.[a-z-]+)\"");
    /** Permissions look the same. */
    private static final Set<String> PERMISSIONS = Set.of("gps.use", "gps.autopilot", "compass.use", "directions.use",
            "directions.reload", "directions.debug");

    @Test
    void theCodeAndTheBundledFileHaveTheSameKeys() throws IOException {
        Set<String> used = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher keys = KEY.matcher(Files.readString(file));
                while (keys.find()) {
                    used.add(keys.group(1));
                }
            }
        }
        used.removeAll(PERMISSIONS);
        YamlConfiguration lang = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/lang.yml").toFile());
        Set<String> shipped = lang.getKeys(true).stream()
                .filter(key -> lang.isString(key) && !key.equals("prefix") && !key.startsWith("driving."))
                .collect(Collectors.toCollection(TreeSet::new));
        Assertions.assertTrue(used.size() > 40, "only found " + used.size() + " keys in the code");
        Assertions.assertEquals(used, shipped);
    }
}
