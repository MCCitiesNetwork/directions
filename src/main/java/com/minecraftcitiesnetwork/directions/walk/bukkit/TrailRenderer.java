package com.minecraftcitiesnetwork.directions.walk.bukkit;

import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * Draws a trail for one player only: a particle at each point, a brighter pulse travelling toward the
 * goal, and a marker at the end.
 */
public final class TrailRenderer {
    /**
     * The stretch of a route to draw now.
     *
     * @param end        where to draw the end marker, or null when the end is not in this stretch
     * @param farSighted drawn past the 32 blocks at which clients usually stop drawing particles
     */
    public record Trail(List<Vector> points, @Nullable Vector end, boolean farSighted) {
    }

    private static final int END_COUNT = 6;

    private final TrailStyle style;
    private final WalkSettings settings;

    public TrailRenderer(TrailStyle style, WalkSettings settings) {
        this.style = style;
        this.settings = settings;
    }

    /** Call every tick; draws every {@code trail-refresh-ticks}, and only then asks for the trail. */
    public void render(Player player, Supplier<Trail> source, long tick) {
        if (tick % settings.trailRefreshTicks() != 0) {
            return;
        }
        Trail trail = source.get();
        List<Vector> points = trail.points();
        if (points.isEmpty()) {
            return;
        }
        long frame = tick / settings.trailRefreshTicks();
        int pulse = (int) ((frame * settings.pulseStep()) % points.size());
        for (int i = 0; i < points.size(); i++) {
            draw(i == pulse ? style.pulse() : style.trail(), player, points.get(i), 1, trail.farSighted());
        }
        if (trail.end() != null) {
            draw(style.end(), player, trail.end(), END_COUNT, trail.farSighted());
        }
    }

    private static void draw(ParticleStyle particle, Player player, Vector at, int count, boolean farSighted) {
        particle.spawn(player, at.getX(), at.getY(), at.getZ(), count, farSighted);
    }
}
