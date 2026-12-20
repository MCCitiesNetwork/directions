package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.TestMessages;
import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigFilesTest {
    private static final Path SHIPPED = Path.of("src/main/resources");

    @TempDir Path folder;
    private final List<String> warnings = new ArrayList<>();

    private static InputStream bundled(String name) {
        try {
            return Files.newInputStream(SHIPPED.resolve(name));
        } catch (IOException e) {
            return null;
        }
    }

    private ConfigFiles.Loaded load() throws IOException {
        return new ConfigFiles(folder, ConfigFilesTest::bundled, warnings::add).load();
    }

    private MessageContainer messages() throws IOException {
        MessageContainer messages = new MessageContainer();
        messages.load(load().messages());
        return messages;
    }

    private DirectionsSettings parse(ConfigFiles.Loaded loaded) {
        return DirectionsSettingsParser.parse(loaded.main(), loaded.names(),
                id -> new DirectionsSettingsParser.Place("world", 1, 2), warnings::add);
    }

    @Test
    void aNewServerGetsTheShippedFilesAndTheDefaultSettings() throws IOException {
        DirectionsSettings settings = parse(load());
        for (String name : List.of("config.yml", "names.yml", "messages.yml")) {
            Assertions.assertArrayEquals(Files.readAllBytes(SHIPPED.resolve(name)), Files.readAllBytes(folder.resolve(name)));
            Assertions.assertArrayEquals(Files.readAllBytes(SHIPPED.resolve(name)),
                    Files.readAllBytes(folder.resolve("defaults").resolve(name)));
        }
        Assertions.assertEquals(WalkSettings.DEFAULTS, settings.walk());
        Assertions.assertEquals(DriveSettings.DEFAULTS, settings.drive());
        Assertions.assertEquals("Town Square Bus Stop", TestMessages.text(settings.displayStop("demo-bus-town-square")));
        Assertions.assertEquals(List.of(), warnings);
    }

    @Test
    void whatTheOperatorLeftOutGetsItsDefaultAndOneWarningForTheFile() throws IOException {
        String own = """
                transfer-penalty: 0
                lines:
                  tram: { type: train, stops: [a, b] }
                walking-paths:
                  window-radius: 100
                """;
        Files.writeString(folder.resolve("config.yml"), own);
        DirectionsSettings settings = parse(load());
        Assertions.assertEquals(0, settings.transferPenalty());
        Assertions.assertEquals(150, settings.maxWalkingDistance());
        Assertions.assertEquals(100, settings.walk().windowRadius());
        Assertions.assertTrue(settings.walk().enabled() && settings.walk().coarse().enabled() && settings.drive().enabled());
        Assertions.assertEquals(DriveSettings.DEFAULTS, settings.drive());
        Assertions.assertEquals(own, Files.readString(folder.resolve("config.yml")));
        Assertions.assertEquals(1, warnings.size(), warnings.toString());
        Assertions.assertTrue(warnings.getFirst().contains("walking-paths.coarse.enabled"), warnings.getFirst());
        Assertions.assertFalse(warnings.getFirst().contains("demo"), warnings.getFirst());
        Assertions.assertFalse(warnings.getFirst().contains("window-radius"), warnings.getFirst());
    }

    @Test
    void theOperatorsWordingWinsAndTheShippedOneFillsTheGaps() throws IOException {
        Files.writeString(folder.resolve("messages.yml"), "gps:\n  stopped: \"Mine\"\n");
        MessageContainer messages = messages();
        Assertions.assertEquals("Mine", messages.miniMessageFormattedFor(MessageKeys.GPS_STOPPED));
        Assertions.assertEquals(TestMessages.shipped().miniMessageFormattedFor(MessageKeys.GPS_USAGE),
                messages.miniMessageFormattedFor(MessageKeys.GPS_USAGE));
        Assertions.assertEquals("gps:\n  stopped: \"Mine\"\n", Files.readString(folder.resolve("messages.yml")));
    }

    @Test
    void messagesAndArrowLabelsOfAnOlderVersionCarryOver() throws IOException {
        Files.writeString(folder.resolve("lang.yml"), "gps:\n  stopped: \"Mine\"\n");
        Files.writeString(folder.resolve("config.yml"), Files.readString(SHIPPED.resolve("config.yml"))
                + "\narrow-label-format: \"To <stop>\"\n");
        MessageContainer messages = messages();
        Assertions.assertEquals("Mine", messages.miniMessageFormattedFor(MessageKeys.GPS_STOPPED));
        Assertions.assertEquals("To <stop>", messages.miniMessageFormattedFor(MessageKeys.NAVIGATION_ARROW_LABEL));
        Assertions.assertEquals(TestMessages.shipped().miniMessageFormattedFor(MessageKeys.NAVIGATION_GPS_ARROW_LABEL),
                messages.miniMessageFormattedFor(MessageKeys.NAVIGATION_GPS_ARROW_LABEL));
        Assertions.assertEquals(2, warnings.size(), warnings.toString());

        Files.writeString(folder.resolve("messages.yml"), "navigation:\n  arrow-label: \"New <stop>\"\n");
        Assertions.assertEquals("New <stop>", messages().miniMessageFormattedFor(MessageKeys.NAVIGATION_ARROW_LABEL));
    }

    @Test
    void aBrokenFileIsRefusedAndLeftAlone() throws IOException {
        Files.writeString(folder.resolve("config.yml"), "lines: [unclosed");
        IOException refused = Assertions.assertThrows(IOException.class, this::load);
        Assertions.assertTrue(refused.getMessage().contains("config.yml") && refused.getMessage().contains("line 1"),
                refused.getMessage());
        Assertions.assertEquals("lines: [unclosed", Files.readString(folder.resolve("config.yml")));
    }

    @Test
    void aWordWhereANumberBelongsIsRefusedWithItsKey() throws IOException {
        Files.writeString(folder.resolve("config.yml"), "walking-paths: { max-drop: lots }");
        IOException refused = Assertions.assertThrows(IOException.class, this::load);
        Assertions.assertTrue(refused.getMessage().contains("config.yml") && refused.getMessage().contains("max-drop"),
                refused.getMessage());
    }

    @Test
    void aStopThatNoWorldHasIsRefused() throws IOException {
        ConfigFiles.Loaded loaded = load();
        IllegalStateException refused = Assertions.assertThrows(IllegalStateException.class, () ->
                DirectionsSettingsParser.parse(loaded.main(), loaded.names(), id -> null, warnings::add));
        Assertions.assertTrue(refused.getMessage().contains("was not found in any world"), refused.getMessage());
    }

    @Test
    void aNegativeDistanceIsRefused() throws IOException {
        Files.writeString(folder.resolve("config.yml"), "stop-arrival-buffer: -1\nlines:\n  l: { stops: [a] }\n");
        ConfigFiles.Loaded loaded = load();
        Assertions.assertThrows(IllegalStateException.class, () -> parse(loaded));
    }

    @Test
    void namesMayHaveColoursAndOthersAreMadeFromTheId() throws IOException {
        Files.writeString(folder.resolve("names.yml"), "stop-display-names:\n  Capital: \"<red>Capital Station\"\n");
        DirectionsSettings settings = parse(load());
        Assertions.assertEquals("Capital Station", TestMessages.text(settings.displayStop("capital")));
        Assertions.assertEquals("Rev Train Capital", TestMessages.text(settings.displayStop("rev-train-capital")));
        Assertions.assertEquals("Reveille Metro Line Bondi", TestMessages.text(settings.displayLine("reveille_metro_line_bondi")));
        Assertions.assertTrue(settings.hasNamedStopDisplay("CAPITAL"));
        Assertions.assertEquals(Map.of(), settings.lineDisplayNames());
    }
}
