package com.minecraftcitiesnetwork.directions.walk;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BlockKindsTest {

    @ParameterizedTest
    @CsvSource({
            "AIR, false, OPEN",
            "STONE, true, SOLID",
            "OAK_LEAVES, true, SOLID",
            "POPPY, false, OPEN",
            "OAK_SIGN, false, OPEN",
            "OAK_WALL_SIGN, false, OPEN",
            "WALL_TORCH, false, OPEN",
            "STONE_PRESSURE_PLATE, true, OPEN",
            "LIGHT_WEIGHTED_PRESSURE_PLATE, true, OPEN",
            "RED_BANNER, true, OPEN",
            "RED_WALL_BANNER, true, OPEN",
            "OAK_HANGING_SIGN, true, OPEN",
            "OAK_WALL_HANGING_SIGN, true, OPEN",
            "DEAD_TUBE_CORAL, true, OPEN",
            "DEAD_TUBE_CORAL_FAN, true, OPEN",
            "DEAD_TUBE_CORAL_WALL_FAN, true, OPEN",
            "DEAD_TUBE_CORAL_BLOCK, true, SOLID",
            "RED_CARPET, true, OPEN",
            "SNOW, true, OPEN",
            "OAK_DOOR, true, DOOR",
            "IRON_DOOR, true, SOLID",
            "IRON_TRAPDOOR, true, SOLID",
            "OAK_FENCE_GATE, true, DOOR",
            "SPRUCE_TRAPDOOR, true, DOOR",
            "OAK_FENCE, true, FENCE",
            "COBBLESTONE_WALL, true, FENCE",
            "GLASS_PANE, true, FENCE",
            "RED_STAINED_GLASS_PANE, true, FENCE",
            "IRON_BARS, true, FENCE",
            "STONE_SLAB, true, HALF",
            "OAK_STAIRS, true, HALF",
            "WATER, false, WATER",
            "KELP_PLANT, false, WATER",
            "LADDER, false, CLIMB",
            "VINE, false, CLIMB",
            "SCAFFOLDING, true, CLIMB",
            "LAVA, false, HAZARD",
            "FIRE, false, HAZARD",
            "CACTUS, true, HAZARD",
            "MAGMA_BLOCK, true, HAZARD",
            "POWDER_SNOW, false, HAZARD",
            "CAMPFIRE, true, HAZARD"
    })
    void classifiesMaterials(String name, boolean solid, BlockKind expected) {
        Assertions.assertEquals(expected, BlockKinds.classify(name, solid));
    }

    @Test
    void passableAndSupportingKinds() {
        Assertions.assertTrue(BlockKind.OPEN.passable());
        Assertions.assertTrue(BlockKind.DOOR.passable());
        Assertions.assertTrue(BlockKind.CLIMB.passable());
        Assertions.assertFalse(BlockKind.WATER.passable());
        Assertions.assertFalse(BlockKind.FENCE.passable());
        Assertions.assertFalse(BlockKind.HAZARD.passable());
        Assertions.assertTrue(BlockKind.SOLID.supports());
        Assertions.assertTrue(BlockKind.HALF.supports());
        Assertions.assertFalse(BlockKind.FENCE.supports());
        Assertions.assertFalse(BlockKind.HAZARD.supports());
        Assertions.assertFalse(BlockKind.WATER.supports());
    }
}
