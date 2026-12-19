package com.minecraftcitiesnetwork.directions.drive;

/** Which side of a player something is on. */
public enum Bearing {
    AHEAD, RIGHT, BEHIND, LEFT;

    public static Bearing of(Point facing, Point from, Point to) {
        double angle = Angles.between(facing, new Point(to.x() - from.x(), 0, to.z() - from.z()));
        if (Math.abs(angle) <= 45) {
            return AHEAD;
        }
        if (Math.abs(angle) >= 135) {
            return BEHIND;
        }
        return angle > 0 ? RIGHT : LEFT;
    }
}
