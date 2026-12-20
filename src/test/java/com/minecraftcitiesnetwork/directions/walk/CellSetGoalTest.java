package com.minecraftcitiesnetwork.directions.walk;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Set;

class CellSetGoalTest {
    private static final double EPS = 1e-9;

    private static CellSetGoal twoCells() {
        return new CellSetGoal(Set.of(Cell.key(10, 65, 10), Cell.key(12, 65, 10)));
    }

    @Test
    void containsOnlyItsCells() {
        CellSetGoal goal = twoCells();
        Assertions.assertTrue(goal.contains(10, 65, 10));
        Assertions.assertTrue(goal.contains(12, 65, 10));
        // Inside the bounding box, but not one of the cells.
        Assertions.assertFalse(goal.contains(11, 65, 10));
        Assertions.assertFalse(goal.contains(10, 66, 10));
    }

    @Test
    void estimateIsDistanceToTheBoundingBox() {
        CellSetGoal goal = twoCells();
        Assertions.assertEquals(10.0, goal.estimate(0, 65, 10), EPS);
        Assertions.assertEquals(0.0, goal.estimate(11, 65, 10), EPS);
        Assertions.assertEquals(new Bounds(10, 65, 10, 12, 65, 10), goal.bounds());
        Assertions.assertTrue(goal.mayOverlap(new Window(0, 0, 10, 10)));
        Assertions.assertFalse(goal.mayOverlap(new Window(0, 0, 9, 9)));
    }

    @Test
    void emptySetIsRejected() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new CellSetGoal(Set.of()));
    }
}
