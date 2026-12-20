package com.minecraftcitiesnetwork.directions.walk;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ColumnDecoderTest {

    private static int[] surfaces(int minY, String bottomUp) {
        return BlockWorld.column(minY, bottomUp).terrain().surfaces(0, 0);
    }

    private static int[] ys(int[] surfaces) {
        int[] out = new int[surfaces.length];
        for (int i = 0; i < surfaces.length; i++) {
            out[i] = Surfaces.y(surfaces[i]);
        }
        return out;
    }

    @Test
    void packRoundTripsNegativeHeightsAndCapsHeadroom() {
        int s = Surfaces.pack(-63, Footing.CLIMB, 12, true, true);
        Assertions.assertEquals(-63, Surfaces.y(s));
        Assertions.assertEquals(Footing.CLIMB, Surfaces.footing(s));
        Assertions.assertEquals(Surfaces.MAX_HEADROOM, Surfaces.headroom(s));
        Assertions.assertTrue(Surfaces.door(s));
        Assertions.assertTrue(Surfaces.halfSupport(s));
    }

    @Test
    void groundOnAFullBlockWithOpenSky() {
        int[] s = surfaces(0, "S...");
        Assertions.assertArrayEquals(new int[]{1}, ys(s));
        Assertions.assertEquals(Footing.GROUND, Surfaces.footing(s[0]));
        Assertions.assertEquals(Surfaces.MAX_HEADROOM, Surfaces.headroom(s[0]));
        Assertions.assertFalse(Surfaces.door(s[0]));
        Assertions.assertFalse(Surfaces.halfSupport(s[0]));
    }

    @Test
    void lowCeilingLimitsHeadroomAndTheRoofIsItsOwnSurface() {
        int[] s = surfaces(0, "S..S");
        Assertions.assertArrayEquals(new int[]{1, 4}, ys(s));
        Assertions.assertEquals(2, Surfaces.headroom(s[0]));
    }

    @Test
    void slabIsAHalfSupport() {
        int[] s = surfaces(0, "H..");
        Assertions.assertArrayEquals(new int[]{1}, ys(s));
        Assertions.assertTrue(Surfaces.halfSupport(s[0]));
    }

    @Test
    void doorwayIsMarked() {
        int[] s = surfaces(0, "SD.");
        Assertions.assertArrayEquals(new int[]{1}, ys(s));
        Assertions.assertTrue(Surfaces.door(s[0]));
    }

    @Test
    void fencesCanNeitherBeStoodOnNorWalkedThrough() {
        Assertions.assertEquals(0, surfaces(0, "F...").length);
        Assertions.assertEquals(0, surfaces(0, "SF..").length);
    }

    @Test
    void hazardsCanNeitherBeStoodOnNorEntered() {
        Assertions.assertEquals(0, surfaces(0, "X...").length);
        Assertions.assertEquals(0, surfaces(0, "SX..").length);
    }

    @Test
    void onlyTheTopOfAWaterColumnIsASurface() {
        int[] s = surfaces(0, "SWW.");
        Assertions.assertArrayEquals(new int[]{2}, ys(s));
        Assertions.assertEquals(Footing.WATER, Surfaces.footing(s[0]));
        Assertions.assertTrue(Surfaces.headroom(s[0]) >= 3);
    }

    @Test
    void ladderIsGroundAtItsFootThenClimbable() {
        int[] s = surfaces(0, "SLLL..");
        Assertions.assertArrayEquals(new int[]{1, 2, 3}, ys(s));
        Assertions.assertEquals(Footing.GROUND, Surfaces.footing(s[0]));
        Assertions.assertEquals(Footing.CLIMB, Surfaces.footing(s[1]));
        Assertions.assertEquals(Footing.CLIMB, Surfaces.footing(s[2]));
    }

    @Test
    void basementAndRooftopInTheSameColumn() {
        int[] s = surfaces(0, "S..SSSSS..");
        Assertions.assertArrayEquals(new int[]{1, 8}, ys(s));
    }

    @Test
    void worksBelowZero() {
        int[] s = surfaces(-64, "S..");
        Assertions.assertArrayEquals(new int[]{-63}, ys(s));
    }

    @Test
    void columnsOfUndecodedChunksAreUnknown() {
        Terrain t = BlockWorld.column(0, "S..").terrain();
        Assertions.assertEquals(null, t.surfaces(16, 0));
        Assertions.assertEquals(0, t.surfaces(5, 5).length);
    }
}
