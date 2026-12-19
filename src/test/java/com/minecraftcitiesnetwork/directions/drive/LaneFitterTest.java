package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaneFitterTest {
    private static final double HALF = 1.12;

    /** Flat ground whose top is at 64, with blocks put on it. */
    static final class Yard implements RoadBlocks {
        private final Map<List<Integer>, Double> put = new HashMap<>();

        Yard put(int x, int y, int z, double height) {
            put.put(List.of(x, y, z), height);
            return this;
        }

        @Override
        public double height(int x, int y, int z) {
            return put.getOrDefault(List.of(x, y, z), y < 64 ? 1.0 : 0.0);
        }
    }

    /** A lane 60 long to the east at z 0.5. South, the right-hand side, is z above that. */
    private static LaneFitter.Fit fit(RoadBlocks blocks) {
        List<Point> lane = new ArrayList<>();
        for (int x = 0; x <= 60; x++) lane.add(new Point(x + 0.5, 63, 0.5));
        return new LaneFitter(blocks, HALF).fit(lane, 0, 64);
    }

    @Test
    void anOpenLaneStaysAsItIs() {
        LaneFitter.Fit fit = fit(new Yard());
        assertArrayEquals(new double[61], fit.offsets());
        assertEquals(-1, fit.wall());
        assertFalse(fit.tight()[30]);
    }

    @Test
    void whatIsNotLoadedIsNotInTheWay() {
        assertArrayEquals(new double[61], fit(RoadBlocks.UNKNOWN).offsets());
    }

    @Test
    void itMovesAsideForAWallAndComesBack() {
        Yard yard = new Yard();
        for (int z = 0; z < 6; z++) yard.put(30, 64, z, 1).put(30, 65, z, 1);
        LaneFitter.Fit fit = fit(yard);
        assertEquals(-1, fit.wall());
        // Its whole length past the wall, with its side clear of it.
        for (int x = 27; x <= 33; x++) assertTrue(fit.offsets()[x] + 0.5 + HALF <= 0, "at " + x + ": " + fit.offsets()[x]);
        assertEquals(0, fit.offsets()[60]);
    }

    @Test
    void aFenceIsAWallButAKerbIsNot() {
        Yard fence = new Yard();
        Yard kerb = new Yard();
        for (int z = -20; z < 20; z++) {
            fence.put(30, 64, z, 1.5);
            for (int x = 30; x < 70; x++) kerb.put(x, 64, z, 1);
        }
        assertEquals(30, fit(fence).wall());
        assertEquals(-1, fit(kerb).wall());
        assertEquals(65, fit(kerb).floors()[40]);
    }

    @Test
    void aGapTooNarrowIsAWall() {
        Yard two = new Yard();
        Yard three = new Yard();
        for (int z = -20; z < 20; z++) {
            if (z != 0 && z != 1) two.put(30, 64, z, 1.5);
            if (z < 0 || z > 2) three.put(30, 64, z, 1.5);
        }
        assertEquals(30, fit(two).wall());
        LaneFitter.Fit fit = fit(three);
        assertEquals(-1, fit.wall());
        assertEquals(1, fit.offsets()[30]);
        assertTrue(fit.tight()[30]);
    }

    @Test
    void itKeepsClearOfLeavesThatItsTailWouldCatchOnAfterAStepUp() {
        Yard yard = new Yard();
        for (int z = -20; z < 20; z++) for (int x = 32; x < 70; x++) yard.put(x, 64, z, 1);
        for (int z = 0; z < 20; z++) yard.put(30, 66, z, 1);
        LaneFitter.Fit fit = fit(yard);
        assertEquals(-1, fit.wall());
        assertTrue(fit.offsets()[30] + 0.5 + HALF <= 0, "under them at " + fit.offsets()[30]);
    }

    @Test
    void itReadsEachBlockOnceALookAndAgainTheNext() {
        Yard yard = new Yard().put(30, 64, 0, 1.5);
        Map<List<Integer>, Integer> reads = new HashMap<>();
        LaneFitter fitter = new LaneFitter((x, y, z) -> {
            reads.merge(List.of(x, y, z), 1, Integer::sum);
            return yard.height(x, y, z);
        }, HALF);
        List<Point> lane = new ArrayList<>();
        for (int x = 0; x <= 60; x++) lane.add(new Point(x + 0.5, 63, 0.5));
        fitter.fit(lane, 0, 64);
        assertTrue(reads.values().stream().allMatch(n -> n == 1));
        fitter.fit(lane, 0, 64);
        assertTrue(reads.values().stream().allMatch(n -> n == 2));
    }

    @Test
    void aDropRightAcrossIsAWall() {
        RoadBlocks cliff = (x, y, z) -> y < (x < 30 ? 64 : 50) ? 1 : 0;
        assertEquals(30, fit(cliff).wall());
    }
}
