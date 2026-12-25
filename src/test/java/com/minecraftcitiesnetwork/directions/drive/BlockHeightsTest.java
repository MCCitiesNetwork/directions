package com.minecraftcitiesnetwork.directions.drive;

import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BlockHeightsTest {
    private static double of(String name, String... properties) {
        Map<String, String> map = new java.util.HashMap<>();
        for (int i = 0; i < properties.length; i += 2) map.put(properties[i], properties[i + 1]);
        return BlockHeights.of(name, map);
    }

    @Test
    void aSlabStoredByNameAloneIsABottomSlab() {
        Assertions.assertEquals(0.5, of("minecraft:stone_slab"));
        Assertions.assertEquals(0.5, of("minecraft:stone_slab", "type", "bottom"));
        Assertions.assertEquals(1, of("minecraft:stone_slab", "type", "top"));
        Assertions.assertEquals(1, of("minecraft:stone_slab", "type", "double"));
    }

    @Test
    void fencesAndWallsAreTallerThanABlock() {
        Assertions.assertEquals(1.5, of("minecraft:oak_fence"));
        Assertions.assertEquals(1.5, of("minecraft:cobblestone_wall"));
        Assertions.assertEquals(1.5, of("minecraft:oak_fence_gate"));
        Assertions.assertEquals(0, of("minecraft:oak_fence_gate", "open", "true"));
    }

    @Test
    void thinThingsHaveTheirOwnHeight() {
        Assertions.assertEquals(1 / 16.0, of("minecraft:red_carpet"));
        Assertions.assertEquals(0, of("minecraft:snow"));
        Assertions.assertEquals(0.25, of("minecraft:snow", "layers", "3"));
        Assertions.assertEquals(3 / 16.0, of("minecraft:oak_trapdoor"));
        Assertions.assertEquals(1, of("minecraft:oak_trapdoor", "open", "true"));
        Assertions.assertEquals(1, of("minecraft:oak_trapdoor", "half", "top"));
    }

    @Test
    void whatYouWalkThroughIsNothing() {
        for (String name : new String[] {"air", "cave_air", "water", "short_grass", "poppy", "torch", "wall_torch",
                "oak_sign", "oak_wall_sign", "rail", "stone_button", "oak_pressure_plate", "vine", "light"}) {
            Assertions.assertEquals(0, of("minecraft:" + name), name);
        }
    }

    @Test
    void blocksAreWholeEvenWhenTheirNamesLookPassable() {
        for (String name : new String[] {"stone", "grass_block", "mushroom_stem", "crimson_stem", "mangrove_roots",
                "fire_coral_block", "oak_stairs", "glass_pane", "oak_leaves"}) {
            Assertions.assertEquals(1, of("minecraft:" + name), name);
        }
    }
}
