package com.minecraftcitiesnetwork.directions.navigation;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Lays out the floating arrow shown in front of a navigating player.
 *
 * <p>The arrow is three bars (shaft and two head branches). Each bar is an entity riding the player,
 * so every offset here is measured from where a passenger sits: just above the player's head.
 * That point rises and falls with the player's eyes when they sneak or swim, so the arrow keeps
 * the same place in view.
 */
final class ArrowShape {
    /** How far ahead of the player's eyes, along where they look, the arrow floats. */
    static final float DISTANCE = 4.0F;
    /** How far above the passenger seat (about head height) the arrow floats. */
    static final float RISE = 0.9F;
    static final float LENGTH = 2.8F;
    static final float HEAD_LENGTH = 1.3F;
    static final float THICKNESS = 0.4F;
    /** Half a degree: at the arrow's distance, three hundredths of a block. */
    private static final double UNSEEN_RADIANS = Math.toRadians(0.5);
    static final double HEAD_ANGLE_DEGREES = 45.0;
    static final double TURN_LIMIT_DEGREES = 15.0;
    /** About how tall the two-line distance label is; a text display grows upward from where it is placed. */
    static final float LABEL_HEIGHT = 0.5F;
    /** The space left between the arrow's lowest point and the top of the label. */
    static final float LABEL_GAP = 0.2F;

    private ArrowShape() {
    }

    /**
     * Returns the shaft, right branch and left branch, each as a transformation of a unit block
     * measured from the passenger seat. Empty when {@code pointing} has no length.
     *
     * @param pointing from the player toward the target
     * @param looking  where the player looks
     */
    static @NotNull List<Transformation> parts(@NotNull Vector pointing, @NotNull Vector looking) {
        return parts(pointing, centre(looking));
    }

    /** The same bars as {@link #parts}, measured from the arrow's own centre instead of the passenger seat. */
    static @NotNull List<Transformation> partsAroundCentre(@NotNull Vector pointing) {
        return parts(pointing, new Vector3f());
    }

    /** Where the arrow's centre sits, measured from the passenger seat, for a player looking along {@code looking}. */
    static @NotNull Vector3f centre(@NotNull Vector looking) {
        return new Vector3f(0, RISE, 0).add(toVector3f(looking.clone().normalize()).mul(DISTANCE));
    }

    /**
     * The distance label under the arrow, measured from the passenger seat, turned to face a player
     * looking along {@code looking}.
     */
    static @NotNull Transformation label(@NotNull Vector pointing, @NotNull Vector looking) {
        return new Transformation(
                centre(looking).sub(0, labelDrop(pointing), 0),
                orientation(looking.clone().multiply(-1)),
                new Vector3f(1, 1, 1),
                new Quaternionf()
        );
    }

    /**
     * How far below the arrow's centre the label is placed so that it clears the arrow: further down
     * when the arrow tilts and its tail or tip reaches below its centre.
     */
    static float labelDrop(@NotNull Vector pointing) {
        float lowest = 0F;
        for (Transformation bar : partsAroundCentre(pointing)) {
            for (int corner = 0; corner < 8; corner++) {
                Vector3f offset = new Vector3f((corner & 1) - 0.5F, ((corner >> 1) & 1) - 0.5F, ((corner >> 2) & 1) - 0.5F)
                        .mul(bar.getScale());
                lowest = Math.min(lowest, bar.getLeftRotation().transform(offset).y + bar.getTranslation().y);
            }
        }
        return -lowest + LABEL_GAP + LABEL_HEIGHT;
    }

    /** {@code drawn} if turning it to {@code wanted} would be too small to see, else {@code wanted}. */
    static @NotNull Vector settle(@Nullable Vector drawn, @NotNull Vector wanted) {
        return drawn != null && drawn.angle(wanted) < UNSEEN_RADIANS ? drawn : wanted.clone();
    }

    private static @NotNull List<Transformation> parts(@NotNull Vector pointing, @NotNull Vector3f centre) {
        if (pointing.lengthSquared() < 1.0E-8) {
            return List.of();
        }
        Quaternionf facing = orientation(pointing);
        // In the arrow's own frame it points along +Z and its head opens across X.
        // The shaft stops short of the tip so its square end stays inside the head's point.
        Vector3f tip = new Vector3f(0, 0, LENGTH / 2F);
        return List.of(
                bar(centre, facing, new Vector3f(0, 0, -THICKNESS / 2F), new Quaternionf(), LENGTH - THICKNESS),
                headBranch(centre, facing, tip, 1),
                headBranch(centre, facing, tip, -1)
        );
    }

    /**
     * Turns {@code current} toward {@code desired} by at most {@link #TURN_LIMIT_DEGREES}, as one tick's step.
     *
     * <p>The client blends each bar's position in a straight line but its rotation along an arc, so a big
     * turn in one step pulls the bars apart mid-blend. Small steps keep the arrow in one piece.
     */
    static @NotNull Vector turnToward(@NotNull Vector current, @NotNull Vector desired) {
        Vector from = current.clone().normalize();
        Vector to = desired.clone().normalize();
        double angle = from.angle(to);
        double limit = Math.toRadians(TURN_LIMIT_DEGREES);
        if (angle <= limit) {
            return to;
        }
        Vector axis = from.getCrossProduct(to);
        if (axis.lengthSquared() < 1.0E-9) {
            // Exactly opposite: swing round level unless pointing straight up or down.
            axis = Math.abs(from.getY()) > 0.99 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
        }
        return from.rotateAroundAxis(axis.normalize(), limit);
    }

    /** Turns +Z toward {@code pointing}, keeping the arrow's X axis level so the head opens sideways. */
    static @NotNull Quaternionf orientation(@NotNull Vector pointing) {
        Vector forward = pointing.clone().normalize();
        float yaw = (float) Math.atan2(forward.getX(), forward.getZ());
        float elevation = (float) Math.asin(Math.max(-1.0, Math.min(1.0, forward.getY())));
        return new Quaternionf().rotationY(yaw).rotateX(-elevation);
    }

    private static @NotNull Transformation headBranch(@NotNull Vector3f centre, @NotNull Quaternionf facing,
            @NotNull Vector3f tip, int side) {
        float angle = (float) Math.toRadians(HEAD_ANGLE_DEGREES);
        Quaternionf turn = new Quaternionf().rotationY(side * angle);
        // The branch's far end sits half a thickness past the tip so the two branches close the point.
        Vector3f backward = turn.transform(new Vector3f(0, 0, -1));
        Vector3f middle = backward.mul(HEAD_LENGTH / 2F - THICKNESS / 2F).add(tip);
        return bar(centre, facing, middle, turn, HEAD_LENGTH);
    }

    private static @NotNull Transformation bar(@NotNull Vector3f centre, @NotNull Quaternionf facing,
            @NotNull Vector3f middle, @NotNull Quaternionf turn, float length) {
        return new Transformation(
                facing.transform(new Vector3f(middle)).add(centre),
                new Quaternionf(facing).mul(turn),
                new Vector3f(THICKNESS, THICKNESS, length),
                new Quaternionf()
        );
    }

    private static @NotNull Vector3f toVector3f(@NotNull Vector vector) {
        return new Vector3f((float) vector.getX(), (float) vector.getY(), (float) vector.getZ());
    }
}
