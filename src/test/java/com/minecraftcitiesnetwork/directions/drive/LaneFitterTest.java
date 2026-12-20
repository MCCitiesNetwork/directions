package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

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

    /** A lane 100 long to the east at z 0.5. South, the right-hand side, is z above that. */
    private static LaneFitter.Fit fit(RoadBlocks blocks) {
        List<Point> lane = new ArrayList<>();
        for (int x = 0; x <= 100; x++) lane.add(new Point(x + 0.5, 63, 0.5));
        return new LaneFitter(new SeenBlocks(blocks), HALF).fit(lane, 0, 64);
    }

    @Test
    void anOpenLaneStaysAsItIs() {
        LaneFitter.Fit fit = fit(new Yard());
        Assertions.assertArrayEquals(new double[101], fit.offsets());
        Assertions.assertEquals(-1, fit.wall());
        Assertions.assertFalse(fit.tight()[30]);
    }

    @Test
    void whatIsNotLoadedIsNotInTheWay() {
        Assertions.assertArrayEquals(new double[101], fit(RoadBlocks.UNKNOWN).offsets());
    }

    @Test
    void itMovesAsideForAWallAndComesBack() {
        Yard yard = new Yard();
        for (int z = 0; z < 6; z++) yard.put(30, 64, z, 1).put(30, 65, z, 1);
        LaneFitter.Fit fit = fit(yard);
        Assertions.assertEquals(-1, fit.wall());
        // Its whole length past the wall, with its side clear of it.
        for (int x = 27; x <= 33; x++) Assertions.assertTrue(fit.offsets()[x] + 0.5 + HALF <= 0, "at " + x + ": " + fit.offsets()[x]);
        Assertions.assertEquals(0, fit.offsets()[100]);
    }

    @Test
    void aFenceIsAWallButAKerbIsNot() {
        Yard fence = new Yard();
        Yard kerb = new Yard();
        for (int z = -20; z < 20; z++) {
            fence.put(30, 64, z, 1.5);
            for (int x = 30; x < 110; x++) kerb.put(x, 64, z, 1);
        }
        Assertions.assertEquals(30, fit(fence).wall());
        Assertions.assertEquals(-1, fit(kerb).wall());
        Assertions.assertEquals(65, fit(kerb).floors()[40]);
    }

    @Test
    void aFenceBehindASlabIsStillAWall() {
        Yard yard = new Yard();
        for (int z = -20; z < 20; z++) yard.put(28, 64, z, 0.5).put(29, 64, z, 0.5).put(30, 64, z, 1.5);
        Assertions.assertEquals(30, fit(yard).wall());
    }

    /** Raised ground along the right of the lane, from that far right of its middle. */
    private static LaneFitter.Fit besideEdge(int from, double height) {
        Yard yard = new Yard();
        for (int x = -5; x < 110; x++) for (int z = from; z < 20; z++) yard.put(x, 64, z, height);
        return fit(yard);
    }

    @Test
    void itDrivesBesideSlabsAndNotWithItsSideOnThem() {
        LaneFitter.Fit fit = besideEdge(1, 0.5);
        for (int x = 10; x <= 60; x++) {
            double side = fit.offsets()[x] + 0.5 + HALF;
            Assertions.assertTrue(side <= 1 - 0.25, "at " + x + " its side is at " + side);
            Assertions.assertEquals(64, fit.floors()[x]);
        }
        Assertions.assertFalse(fit.tight()[30]);
        Assertions.assertEquals(-1, fit.wall());
    }

    @Test
    void itLeavesRoomToAnEdgeItWouldOnlyJustMiss() {
        // Its side is 0.38 from the edge, less than it strays.
        Assertions.assertTrue(besideEdge(2, 0.5).offsets()[30] <= -0.5);
        Assertions.assertTrue(besideEdge(2, 1).offsets()[30] <= -0.5);
        Assertions.assertEquals(0, besideEdge(3, 0.5).offsets()[30]);
    }

    @Test
    void itLeavesAKerbThatTheMapHasTheLaneOn() {
        LaneFitter.Fit fit = besideEdge(0, 0.5);
        Assertions.assertTrue(fit.offsets()[50] + 0.5 + HALF <= 0, "at " + fit.offsets()[50]);
        Assertions.assertEquals(64, fit.floors()[50]);
    }

    @Test
    void slabsRightAcrossTheRoadAreNoReasonToMove() {
        Yard yard = new Yard();
        for (int x = 30; x < 110; x++) for (int z = -20; z < 20; z++) yard.put(x, 64, z, 0.5);
        Assertions.assertArrayEquals(new double[101], fit(yard).offsets());
    }

    @Test
    void itKeepsToTheMiddleBetweenTwoEdges() {
        Yard yard = new Yard();
        for (int x = -5; x < 110; x++) {
            for (int z = -20; z < 20; z++) {
                if (z < -2 || z > 0) yard.put(x, 64, z, 0.5);
            }
        }
        // Three blocks of road, from z -2 to 1.
        Assertions.assertEquals(-1, fit(yard).offsets()[30]);
    }

    @Test
    void aGapTooNarrowIsAWall() {
        Yard two = new Yard();
        Yard three = new Yard();
        for (int z = -20; z < 20; z++) {
            if (z != 0 && z != 1) two.put(30, 64, z, 1.5);
            if (z < 0 || z > 2) three.put(30, 64, z, 1.5);
        }
        Assertions.assertEquals(30, fit(two).wall());
        LaneFitter.Fit fit = fit(three);
        Assertions.assertEquals(-1, fit.wall());
        Assertions.assertEquals(1, fit.offsets()[30]);
        Assertions.assertTrue(fit.tight()[30]);
    }

    @Test
    void itKeepsClearOfLeavesThatItsTailWouldCatchOnAfterAStepUp() {
        Yard yard = new Yard();
        for (int z = -20; z < 20; z++) for (int x = 32; x < 110; x++) yard.put(x, 64, z, 1);
        for (int z = 0; z < 20; z++) yard.put(30, 66, z, 1);
        LaneFitter.Fit fit = fit(yard);
        Assertions.assertEquals(-1, fit.wall());
        Assertions.assertTrue(fit.offsets()[30] + 0.5 + HALF <= 0, "under them at " + fit.offsets()[30]);
    }

    @Test
    void itReadsEachBlockOnceALookAndAgainTheNext() {
        Yard yard = new Yard().put(30, 64, 0, 1.5);
        Map<List<Integer>, Integer> reads = new HashMap<>();
        SeenBlocks seen = new SeenBlocks((x, y, z) -> {
            reads.merge(List.of(x, y, z), 1, Integer::sum);
            return yard.height(x, y, z);
        });
        LaneFitter fitter = new LaneFitter(seen, HALF);
        List<Point> lane = new ArrayList<>();
        for (int x = 0; x <= 60; x++) lane.add(new Point(x + 0.5, 63, 0.5));
        fitter.fit(lane, 0, 64);
        Assertions.assertTrue(reads.values().stream().allMatch(n -> n == 1));
        seen.forget();
        fitter.fit(lane, 0, 64);
        Assertions.assertTrue(reads.values().stream().allMatch(n -> n == 2));
    }

    @Test
    void aDropRightAcrossIsAWall() {
        RoadBlocks cliff = (x, y, z) -> y < (x < 30 ? 64 : 50) ? 1 : 0;
        Assertions.assertEquals(30, fit(cliff).wall());
    }
}
