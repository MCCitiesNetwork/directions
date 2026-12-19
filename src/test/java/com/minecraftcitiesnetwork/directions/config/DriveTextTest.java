package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.drive.Bearing;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot;
import com.minecraftcitiesnetwork.directions.drive.TurnKind;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Every key the label can ask for has text in the bundled lang.yml. */
class DriveTextTest {
    @Test
    void everyKeyHasText() {
        YamlConfiguration lang = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/lang.yml").toFile());
        List<String> keys = new ArrayList<>(List.of("label", "label-end", "turn-in", "turn-now", "continue",
                "head-to-road", "up", "down", "no-route",
                "chat.route", "chat.new-route", "chat.coming", "chat.now", "chat.arriving", "autopilot.started", "autopilot.ended", "autopilot.cancelled",
                "autopilot.button.start", "autopilot.button.resume", "autopilot.button.hover",
                "autopilot.waiting.no-route", "autopilot.waiting.off-road", "autopilot.waiting.wrong-way", "autopilot.waiting.let-go"));
        for (var refusal : DriveAutopilot.Refusal.values())
            if (refusal != DriveAutopilot.Refusal.OFF_ROAD && refusal != DriveAutopilot.Refusal.WRONG_WAY) keys.add("autopilot.refused." + DriveAutopilot.key(refusal));
        for (var stop : DriveAutopilot.Stop.values()) keys.add("autopilot.stopped." + DriveAutopilot.key(stop));
        for (TurnKind kind : TurnKind.values()) keys.add("turn." + kind.key());
        for (Bearing bearing : Bearing.values()) keys.add("side." + bearing.name().toLowerCase(Locale.ROOT));
        for (String key : keys) assertNotNull(lang.getString("driving." + key), "driving." + key);
        assertFalse(lang.saveToString().toLowerCase(Locale.ROOT).contains("park here"));
    }
}
