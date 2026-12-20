package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.DriveCues;
import com.minecraftcitiesnetwork.directions.drive.DrivePolicy;
import com.minecraftcitiesnetwork.directions.drive.DriveReadout;
import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import com.minecraftcitiesnetwork.directions.drive.Point;
import com.minecraftcitiesnetwork.directions.drive.RoadRoute;
import com.minecraftcitiesnetwork.directions.walk.Goal;
import com.minecraftcitiesnetwork.directions.walk.bukkit.TrailRenderer;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkSearchService;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Guides one player by road to one destination, in one world. Main thread. */
public final class DriveGuide {
    /** Above a road's top block: just clear of the surface. */
    private static final double TRAIL_HEIGHT = 1.2;

    private final World world;
    private final DriveSettings settings;
    private final DrivePolicy policy;

    /** @param walking finds the street a building opens on to; without it the nearest roads are used */
    public DriveGuide(@NotNull RoadNetworks networks, RoadNetworks.@NotNull Roads roads, @NotNull World world,
            @NotNull Goal goal,
                      @NotNull DriveSettings settings, @Nullable WalkSearchService walking) {
        this.world = world;
        this.settings = settings;
        this.policy = new DrivePolicy(roads.network(), goal.bounds(), networks::searched);
        if (walking == null) {
            policy.ends(roads.ends().nearest(goal.bounds()));
        } else {
            walking.roadEnds(world, roads.ends(), goal).thenAccept(policy::ends);
        }
    }

    public @NotNull World world() {
        return world;
    }

    public void tick(@NotNull Player player) {
        policy.tick(System.currentTimeMillis(), point(player.getLocation()));
    }

    /** The route being followed, or null while there is none. */
    public @Nullable RoadRoute route() {
        return policy.route();
    }

    /** How far along {@link #route()} the player is. */
    public double along() {
        return policy.along();
    }

    public DrivePolicy.@NotNull State state() {
        return policy.state();
    }

    /** @param direct the distance to the destination in a straight line */
    public @NotNull DriveReadout readout(@NotNull Player player, @NotNull Location target, double direct) {
        Location at = player.getLocation();
        Vector facing = at.getDirection();
        return DriveReadout.of(policy, settings, point(at), new Point(facing.getX(), 0, facing.getZ()), point(target), direct);
    }

    public @NotNull Location arrowTarget(@NotNull Location target) {
        Point to = DriveReadout.arrow(policy, point(target));
        return new Location(world, to.x(), to.y(), to.z());
    }

    public TrailRenderer.@NotNull Trail trail() {
        DriveReadout.Trail trail = DriveReadout.trail(policy, settings);
        List<Vector> points = trail.points().stream()
                .map(p -> new Vector(p.x(), p.y() + TRAIL_HEIGHT, p.z())).toList();
        return new TrailRenderer.Trail(points, trail.turnFrom(), trail.turnTo(), null, true);
    }

    /** What to say in chat this tick, or null. */
    public DriveCues.@Nullable Cue cue(@NotNull DriveCues cues, @NotNull DriveReadout readout) {
        return cues.next(System.currentTimeMillis(), policy, readout);
    }

    public boolean takeNoRouteMessage() {
        return policy.takeNoRouteMessage();
    }

    private static @NotNull Point point(@NotNull Location at) {
        return new Point(at.getX(), at.getY(), at.getZ());
    }
}
