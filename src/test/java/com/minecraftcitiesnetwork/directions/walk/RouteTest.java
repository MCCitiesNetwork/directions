package com.minecraftcitiesnetwork.directions.walk;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class RouteTest {
    private static final double EPS = 1e-9;

    private static Route line(int fromX, int toX) {
        List<Cell> cells = new ArrayList<>();
        for (int x = fromX; x <= toX; x++) {
            cells.add(new Cell(x, 65, 0));
        }
        return Route.of(cells, true, 0);
    }

    @Test
    void cellKeysAreDistinctForNeighboursAndNegatives() {
        Assertions.assertTrue(Cell.key(0, 65, 0) != Cell.key(1, 65, 0));
        Assertions.assertTrue(Cell.key(-1, 65, 0) != Cell.key(1, 65, 0));
        Assertions.assertTrue(Cell.key(0, -64, 0) != Cell.key(0, 64, 0));
        Assertions.assertTrue(Cell.key(0, 65, -1) != Cell.key(0, 65, 1));
    }

    @Test
    void lengthAndRemaining() {
        Route r = line(0, 10);
        Assertions.assertEquals(11, r.size());
        Assertions.assertEquals(10.0, r.length(), EPS);
        Assertions.assertEquals(new Cell(10, 65, 0), r.end());
        Assertions.assertEquals(6.0, r.remainingFrom(4, 4.5, 65, 0.5), EPS);
    }

    @Test
    void diagonalStepsCountTheirTrueLength() {
        Route r = Route.of(List.of(new Cell(0, 65, 0), new Cell(1, 65, 1), new Cell(2, 66, 1)), false, 7);
        Assertions.assertEquals(Math.sqrt(2) + Math.sqrt(2), r.length(), EPS);
        Assertions.assertFalse(r.complete());
        Assertions.assertEquals(7.0, r.endEstimate(), EPS);
    }

    @Test
    void nearestIndexSearchesForwardFromTheHint() {
        Route r = line(0, 100);
        Assertions.assertEquals(42, r.nearestIndex(42.5, 65, 0.5, 40));
        Assertions.assertEquals(80, r.nearestIndex(80.5, 65, 0.5, 2));
        Assertions.assertEquals(0, r.nearestIndex(-5, 65, 0.5, 0));
    }

    @Test
    void nearestIndexPrefersTheNearbySectionOnALoop() {
        // Out along z = 0 and back along z = 2: near (5, 1) both legs are 1 block away.
        List<Cell> cells = new ArrayList<>();
        for (int x = 0; x <= 10; x++) {
            cells.add(new Cell(x, 65, 0));
        }
        for (int x = 10; x >= 0; x--) {
            cells.add(new Cell(x, 65, 2));
        }
        Route r = Route.of(cells, true, 0);
        Assertions.assertEquals(5, r.nearestIndex(5.5, 65, 1.5, 4));
    }

    @Test
    void indexAheadWalksTheGivenDistance() {
        Route r = line(0, 10);
        Assertions.assertEquals(6, r.indexAhead(0, 6));
        Assertions.assertEquals(10, r.indexAhead(8, 6));
    }

    @Test
    void firstMissingFindsABlockedCell() {
        BlockWorld world = new BlockWorld(64).fill(0, 64, 0, 10, 64, 0, BlockKind.SOLID);
        Route r = line(0, 10);
        Assertions.assertEquals(-1, r.firstMissing(world.terrain(), 0, 40));
        world.set(5, 65, 0, BlockKind.SOLID).set(5, 66, 0, BlockKind.SOLID);
        Assertions.assertEquals(5, r.firstMissing(world.terrain(), 2, 40));
        Assertions.assertEquals(-1, r.firstMissing(world.terrain(), 6, 40));
        Assertions.assertEquals(-1, r.firstMissing((x, z) -> null, 0, 40));
    }

    @Test
    void asPartialKeepsCellsAndSetsTheEstimate() {
        Route complete = line(0, 10);
        Route partial = complete.asPartial(42.0);
        Assertions.assertFalse(partial.complete());
        Assertions.assertEquals(42.0, partial.endEstimate(), EPS);
        Assertions.assertEquals(complete.size(), partial.size());
        for (int i = 0; i < complete.size(); i++) {
            Assertions.assertEquals(complete.cell(i), partial.cell(i));
        }
        Assertions.assertEquals(complete.length(), partial.length(), EPS);
        Assertions.assertTrue(complete.complete());
        Assertions.assertEquals(0.0, complete.endEstimate(), EPS);
    }
}
