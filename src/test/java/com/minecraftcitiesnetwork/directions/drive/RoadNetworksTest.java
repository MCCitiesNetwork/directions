package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.drive.bukkit.RoadNetworks;
import com.minecraftcitiesnetwork.directions.i18n.TestMessages;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RoadNetworksTest {
    @TempDir Path folder;

    @Test
    void readsGoodFilesAndWarnsOnceAboutABadOne() throws Exception {
        Files.copy(Path.of("road-network/Reveille.json"), folder.resolve("Reveille.json"));
        Files.writeString(folder.resolve("Broken.json"), "{\"version\":9}");
        Files.writeString(folder.resolve("notes.txt"), "not a road file");
        List<String> warnings = new ArrayList<>();
        RoadNetworks networks = new RoadNetworks(folder, warnings::add);
        Assertions.assertEquals(1390, networks.in("Reveille").network().roads().size());
        Assertions.assertNull(networks.in("Broken"));
        Assertions.assertNull(networks.in("world"));
        Assertions.assertEquals(1, warnings.size());
        Assertions.assertTrue(warnings.getFirst().contains("Broken.json") && warnings.getFirst().contains("version 9"));
    }

    @Test
    void warmingUpDrivesRealRoutes() throws Exception {
        Files.copy(Path.of("road-network/Reveille.json"), folder.resolve("Reveille.json"));
        List<DriveReadout.Kind> seen = new ArrayList<>();
        new RoadNetworks(folder, w -> { }).warmUp((readout, cue) -> seen.add(readout.kind()));
        Assertions.assertTrue(seen.contains(DriveReadout.Kind.TURN_IN) && seen.contains(DriveReadout.Kind.CONTINUE), seen.toString());
    }

    @Test
    void aMissingFolderIsFine() {
        List<String> warnings = new ArrayList<>();
        Assertions.assertNull(new RoadNetworks(folder.resolve("none"), warnings::add).in("Reveille"));
        Assertions.assertTrue(warnings.isEmpty());
    }

    @Test
    void describesTheSlowestSearch() {
        RoadNetworks networks = new RoadNetworks(folder, w -> { });
        networks.searched(1_200_000);
        networks.searched(300_000);
        Assertions.assertEquals("Roads in world: 0, slowest route search 1.2 ms", TestMessages.text(networks.describe("world")));
    }
}
