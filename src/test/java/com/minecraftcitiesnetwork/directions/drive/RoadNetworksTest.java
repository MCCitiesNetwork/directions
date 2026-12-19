package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.drive.bukkit.RoadNetworks;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoadNetworksTest {
    @TempDir Path folder;

    @Test
    void readsGoodFilesAndWarnsOnceAboutABadOne() throws Exception {
        Files.copy(Path.of("road-network/Reveille.json"), folder.resolve("Reveille.json"));
        Files.writeString(folder.resolve("Broken.json"), "{\"version\":9}");
        Files.writeString(folder.resolve("notes.txt"), "not a road file");
        List<String> warnings = new ArrayList<>();
        RoadNetworks networks = new RoadNetworks(folder, warnings::add);
        assertEquals(1390, networks.in("Reveille").network().roads().size());
        assertNull(networks.in("Broken"));
        assertNull(networks.in("world"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("Broken.json") && warnings.getFirst().contains("version 9"));
    }

    @Test
    void warmingUpDrivesRealRoutes() throws Exception {
        Files.copy(Path.of("road-network/Reveille.json"), folder.resolve("Reveille.json"));
        List<DriveReadout.Kind> seen = new ArrayList<>();
        new RoadNetworks(folder, w -> { }).warmUp((readout, cue) -> seen.add(readout.kind()));
        assertTrue(seen.contains(DriveReadout.Kind.TURN_IN) && seen.contains(DriveReadout.Kind.CONTINUE), seen.toString());
    }

    @Test
    void aMissingFolderIsFine() {
        List<String> warnings = new ArrayList<>();
        assertNull(new RoadNetworks(folder.resolve("none"), warnings::add).in("Reveille"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    void describesTheSlowestSearch() {
        RoadNetworks networks = new RoadNetworks(folder, w -> { });
        networks.searched(1_200_000);
        networks.searched(300_000);
        assertEquals("Roads in world: 0, slowest route search 1.2 ms", networks.describe("world"));
    }
}
