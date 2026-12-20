package com.minecraftcitiesnetwork.directions.config;

import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

class WalkSettingsParserTest {
    private static MainSettings.WalkingPaths section(String yaml) {
        try {
            return ConfigFiles.yaml().source(() -> new BufferedReader(new StringReader(yaml))).build().load()
                    .get(MainSettings.WalkingPaths.class);
        } catch (ConfigurateException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void defaultSectionParsesToTheDefaultsWithoutWarnings() {
        List<String> warnings = new ArrayList<>();
        WalkSettings settings = WalkSettingsParser.parse(MainSettings.WalkingPaths.DEFAULTS, warnings::add);
        Assertions.assertEquals(WalkSettings.DEFAULTS, settings);
        Assertions.assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void outOfRangeValuesFallBackWithAWarningEach() {
        MainSettings.WalkingPaths section = section("""
                window-radius: 5000
                water-cost: 0.5
                max-drop: 9
                """);
        List<String> warnings = new ArrayList<>();
        WalkSettings settings = WalkSettingsParser.parse(section, warnings::add);
        Assertions.assertEquals(80, settings.windowRadius());
        Assertions.assertEquals(2.5, settings.waterCost());
        Assertions.assertEquals(3, settings.maxDrop());
        Assertions.assertEquals(3, warnings.size());
        Assertions.assertTrue(warnings.get(0).contains("walking-paths.window-radius"), warnings.get(0));
    }

    @Test
    void disabledIsKept() {
        MainSettings.WalkingPaths section = section("""
                enabled: false
                """);
        Assertions.assertFalse(WalkSettingsParser.parse(section, w -> { }).enabled());
    }

    @Test
    void missingParticleFallsBackToTheDefault() {
        MainSettings.WalkingPaths section = section("""
                particles:
                  pulse: { type: " " }
                """);
        WalkSettings settings = WalkSettingsParser.parse(section, w -> { });
        Assertions.assertEquals(WalkSettings.DEFAULTS.trailParticle(), settings.trailParticle());
        Assertions.assertEquals(WalkSettings.DEFAULTS.pulseParticle(), settings.pulseParticle());
    }

    @Test
    void settingsProduceTheWalkerAndTuning() {
        WalkSettings d = WalkSettings.DEFAULTS;
        Assertions.assertEquals(3, d.walker().maxDrop());
        Assertions.assertEquals(48.0, d.tuning().extendDistance());
        Assertions.assertEquals(2000L, d.tuning().cooldownMillis());
    }

    @Test
    void coarseDefaultsApply() {
        List<String> warnings = new ArrayList<>();
        WalkSettings settings = WalkSettingsParser.parse(MainSettings.WalkingPaths.DEFAULTS, warnings::add);
        Assertions.assertEquals(WalkSettings.CoarseSettings.DEFAULTS, settings.coarse());
        Assertions.assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void coarseBuildRateOutOfRangeFallsBack() {
        MainSettings.WalkingPaths section = section("""
                coarse:
                  build-chunks-per-tick: 0
                """);
        List<String> warnings = new ArrayList<>();
        WalkSettings settings = WalkSettingsParser.parse(section, warnings::add);
        Assertions.assertEquals(4, settings.coarse().buildChunksPerTick());
        Assertions.assertEquals(1, warnings.size());
        Assertions.assertTrue(warnings.get(0).contains("walking-paths.coarse.build-chunks-per-tick"), warnings.get(0));
    }

    @Test
    void coarseExpansionsOutOfRangeFallsBack() {
        MainSettings.WalkingPaths section = section("""
                coarse:
                  max-expansions: 10
                """);
        List<String> warnings = new ArrayList<>();
        WalkSettings settings = WalkSettingsParser.parse(section, warnings::add);
        Assertions.assertEquals(50_000, settings.coarse().maxExpansions());
        Assertions.assertEquals(1, warnings.size());
        Assertions.assertTrue(warnings.get(0).contains("walking-paths.coarse.max-expansions"), warnings.get(0));
    }
}
