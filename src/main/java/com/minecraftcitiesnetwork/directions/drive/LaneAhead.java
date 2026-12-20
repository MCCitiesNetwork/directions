package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/** Looks along the lane an autopilot is about to drive. */
public final class LaneAhead {
    /** Between the sides of two vehicles. Half a block, so that cars can pass on a street 6 wide. */
    private static final double MARGIN = 0.5;
    private static final double HEIGHT = 3;

    private LaneAhead() {
    }

    /**
     * How far the nose can go before it meets something, or infinity when nothing is in the way.
     *
     * @param along how far along the lane the vehicle is
     * @param nose  how far its nose is ahead of that
     * @param reach how far ahead of the nose to look
     */
    public static double clear(@NotNull Line lane, double along, double nose, double reach, double halfWidth,
            @NotNull List<Obstacle> obstacles) {
        double clear = Double.POSITIVE_INFINITY;
        for (Obstacle obstacle : obstacles) {
            Point at = obstacle.at();
            Line.Near near = lane.nearest(at.x(), at.z(), along, along + nose + reach);
            if (near.along() > along + nose && near.distance() < halfWidth + obstacle.radius() + MARGIN
                    && Math.abs(near.point().y() - at.y()) < HEIGHT) {
                clear = Math.min(clear, Math.max(0, near.along() - along - nose - obstacle.radius()));
            }
        }
        return clear;
    }
}
