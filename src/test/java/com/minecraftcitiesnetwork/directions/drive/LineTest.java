package com.minecraftcitiesnetwork.directions.drive;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LineTest {
    private static final Line L = new Line(List.of(new Point(0, 64, 0), new Point(100, 64, 0), new Point(100, 74, 50)));

    @Test
    void lengthIsHorizontal() { assertEquals(150, L.length(), 1e-9); }

    @Test
    void pointAlongInterpolatesHeightAndClamps() {
        assertEquals(new Point(100, 69, 25), L.at(125));
        assertEquals(new Point(0, 64, 0), L.at(-5));
        assertEquals(new Point(100, 74, 50), L.at(999));
    }

    @Test
    void nearestStaysInsideTheWindow() {
        assertEquals(40, L.nearest(40, 3, 0, 150).along(), 1e-9);
        assertEquals(3, L.nearest(40, 3, 0, 150).distance(), 1e-9);
        assertEquals(60, L.nearest(40, 3, 60, 150).along(), 1e-9);
    }

    @Test
    void reversedRunsTheOtherWay() { assertEquals(L.at(30), L.reversed().at(120)); }

    @Test
    void partKeepsTheCorner() {
        Line part = L.part(90, 110);
        assertEquals(20, part.length(), 1e-9);
        assertEquals(new Point(100, 64, 0), part.at(10));
    }

    @Test
    void aRightTurnIsPositive() {
        assertEquals(90, Angles.between(1, 0, 0, 1), 1e-9);   // east, then south
        assertEquals(-90, Angles.between(1, 0, 0, -1), 1e-9);
    }
}
