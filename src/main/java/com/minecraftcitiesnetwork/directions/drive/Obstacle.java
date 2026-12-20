package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/** Something round in the way of an autopilot. */
public record Obstacle(@NotNull Point at, double radius) {
    /** Another vehicle, as circles as wide as it is from its tail to its nose. */
    public static @NotNull List<Obstacle> vehicle(@NotNull Point at, @NotNull Point facing, double ahead, double behind,
            double halfWidth) {
        double length = Math.hypot(facing.x(), facing.z());
        double first = Math.min(halfWidth - behind, 0);
        double last = Math.max(ahead - halfWidth, 0);
        int steps = Math.max(1, (int) Math.ceil((last - first) / halfWidth));
        List<Obstacle> circles = new ArrayList<>();
        for (int i = 0; i <= steps; i++) {
            double along = (first + (last - first) * i / steps) / length;
            circles.add(new Obstacle(new Point(at.x() + facing.x() * along, at.y(), at.z() + facing.z() * along), halfWidth));
        }
        return circles;
    }
}
