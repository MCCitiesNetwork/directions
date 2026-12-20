package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.AutopilotControls;
import com.minecraftcitiesnetwork.directions.drive.AutopilotVehicle;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Refusal;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Stop;
import com.minecraftcitiesnetwork.directions.drive.DrivePolicy;
import com.minecraftcitiesnetwork.directions.drive.DriveRecording;
import com.minecraftcitiesnetwork.directions.drive.DriveRecordings;
import com.minecraftcitiesnetwork.directions.drive.LaneAhead;
import com.minecraftcitiesnetwork.directions.drive.Line;
import com.minecraftcitiesnetwork.directions.drive.Obstacle;
import com.minecraftcitiesnetwork.directions.drive.Point;
import com.minecraftcitiesnetwork.directions.drive.RoadRoute;
import com.minecraftcitiesnetwork.vehicles.api.Autopilot;
import com.minecraftcitiesnetwork.vehicles.api.VehicleRef;
import com.minecraftcitiesnetwork.vehicles.api.VehicleSize;
import com.minecraftcitiesnetwork.vehicles.api.VehiclesApi;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Autopilots for the Vehicles plugin. Load it only when that plugin has them: see {@link Autopilots#find()}. */
final class VehicleAutopilots implements Autopilots {
    private static final int LOOK_TICKS = 4;
    private static final double LANE_STEP = 4;
    /** Round the lane, to catch whatever reaches into it. */
    private static final double LANE_SIDE = 4;
    /** The longest a vehicle reaches from its position. */
    private static final double LONGEST = 24;
    /** Behind its tail, to back up. */
    private static final double BEHIND = 8;

    private final Executor searches;
    private final DriveRecordings recordings;

    VehicleAutopilots(@NotNull Executor searches, @NotNull DriveRecordings recordings) {
        this.searches = searches;
        this.recordings = recordings;
    }

    @Override
    public boolean allowed(@NotNull Player player) {
        VehicleRef vehicle = api().drivenBy(player);
        return vehicle != null && vehicle.allowsAutopilot();
    }

    @Override
    public @Nullable Refusal refusal(@NotNull Player player, @NotNull DriveGuide guide) {
        VehicleRef vehicle = api().drivenBy(player);
        if (vehicle == null) {
            return Refusal.NOT_DRIVING;
        }
        if (!vehicle.allowsAutopilot()) {
            return Refusal.NOT_ALLOWED;
        }
        if (guide.state() == DrivePolicy.State.CLOSE || guide.state() == DrivePolicy.State.FINISHED) {
            return Refusal.CLOSE_BY;
        }
        return DriveAutopilot.refusal(guide.route(), guide.along(), point(vehicle.location()));
    }

    @Override
    public @Nullable Drive start(@NotNull Player player, @NotNull DriveGuide guide, Consumer<@Nullable Stop> ended) {
        VehiclesApi api = api();
        VehicleRef vehicle = api.drivenBy(player);
        if (vehicle == null) {
            return null;
        }
        Driver driver = new Driver(api, vehicle, guide, searches, recordings, ended);
        return vehicle.engageAutopilot(driver) ? driver : null;
    }

    /** The numbers of its roads, with + or - for the way along each. */
    private static @NotNull String roads(@NotNull RoadRoute route) {
        return route.stretches().stream().map(stretch -> stretch.road().road().id() + (stretch.road().forward() ? "+" : "-"))
                .collect(Collectors.joining(" "));
    }

    private static @NotNull VehiclesApi api() {
        return Objects.requireNonNull(Bukkit.getServicesManager().load(VehiclesApi.class), "Vehicles is not enabled");
    }

    private static @NotNull Point point(@NotNull Location at) {
        return new Point(at.getX(), at.getY(), at.getZ());
    }

    private static @NotNull Point facing(@NotNull VehicleRef vehicle) {
        double yaw = Math.toRadians(vehicle.yaw());
        return new Point(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private static final class Driver implements Autopilot, Drive {
        private final VehiclesApi api;
        private final VehicleRef vehicle;
        private final VehicleSize size;
        private final DriveAutopilot pilot;
        private final Consumer<@Nullable Stop> ended;
        /** Null when drives are not recorded. */
        private final @Nullable DriveRecording recording;
        private RoadRoute route;
        private List<Obstacle> obstacles = List.of();
        private int ticks;
        private long nanos;

        Driver(@NotNull VehiclesApi api, @NotNull VehicleRef vehicle, @NotNull DriveGuide guide,
                @NotNull Executor searches, @NotNull DriveRecordings recordings, Consumer<@Nullable Stop> ended) {
            this.api = api;
            this.vehicle = vehicle;
            this.size = vehicle.size();
            this.ended = ended;
            this.route = guide.route();
            World world = vehicle.location().getWorld();
            AutopilotVehicle figures = new AutopilotVehicle(vehicle.autopilotSpeed(), vehicle.turnRate(),
                    vehicle.braking(), size.ahead(), size.behind(), size.halfWidth());
            this.pilot = new DriveAutopilot(figures, new WorldBlocks(world), searches);
            pilot.follow(route, guide.along());
            this.recording = recordings.start(world.getName(), figures);
            if (recording != null) {
                recording.route(roads(route), guide.along());
            }
        }

        @Override
        public @NotNull Controls controls() {
            long began = System.nanoTime();
            if (pilot.done()) {
                release();
                return new Controls(0, 0);
            }
            Location at = vehicle.location();
            double speed = vehicle.speed();
            if (ticks++ % LOOK_TICKS == 0 || pilot.backing()) {
                obstacles = look(at);
            }
            double clear = LaneAhead.clear(pilot.lane(), pilot.along(), size.ahead(), pilot.sight(), size.halfWidth(), obstacles);
            double behind = LaneAhead.clear(back(at), 0, size.behind(), BEHIND, size.halfWidth(), obstacles);
            AutopilotControls controls = pilot.tick(point(at), facing(vehicle), speed, clear, behind);
            if (recording != null) {
                recording.add(new DriveRecording.Tick(point(at), vehicle.yaw(), speed, controls, clear, behind,
                        pilot.along(), pilot.lane().at(pilot.along()), pilot.wall(), pilot.doing()));
            }
            nanos += System.nanoTime() - began;
            return new Controls(controls.throttle(), controls.steer());
        }

        /** The line it would take straight back. */
        private @NotNull Line back(@NotNull Location at) {
            Point facing = facing(vehicle);
            double far = size.behind() + BEHIND;
            return new Line(List.of(point(at),
                    new Point(at.getX() - facing.x() * far, at.getY(), at.getZ() - facing.z() * far)));
        }

        private @NotNull List<Obstacle> look(@NotNull Location from) {
            World world = from.getWorld();
            Line lane = pilot.lane();
            double to = pilot.along() + size.ahead() + pilot.sight() + LOOK_TICKS;
            BoundingBox box = BoundingBox.of(from, 0, 0, 0);
            Point tail = back(from).points().getLast();
            box.union(tail.x(), tail.y(), tail.z());
            for (double along = pilot.along(); along < to + LANE_STEP; along += LANE_STEP) {
                Point p = lane.at(along);
                BoundingBox here = new BoundingBox(p.x(), p.y(), p.z(), p.x(), p.y(), p.z());
                box.union(here);
            }
            box.expand(LANE_SIDE);
            List<Obstacle> found = new ArrayList<>();
            for (Entity entity : world.getNearbyEntities(box, VehicleAutopilots::isInTheWay)) {
                found.add(new Obstacle(point(entity.getLocation()), entity.getWidth() / 2));
            }
            box.expand(LONGEST);
            for (VehicleRef other : api.vehicles()) {
                Location at = other.location();
                if (at.getWorld() == world && box.contains(at.getX(), at.getY(), at.getZ()) && !other.id().equals(vehicle.id())) {
                    VehicleSize its = other.size();
                    found.addAll(Obstacle.vehicle(point(at), facing(other), its.ahead(), its.behind(), its.halfWidth()));
                }
            }
            return found;
        }

        @Override
        public void ended(@NotNull End reason) {
            if (recording != null) {
                recording.end(reason == End.RELEASED && pilot.done() ? String.valueOf(pilot.stop()) : reason.name());
            }
            ended.accept(switch (reason) {
                case DRIVER_INPUT -> Stop.TAKEN_OVER;
                case NO_ENGINE -> Stop.NO_ENGINE;
                case FAILED -> Stop.FAILED;
                case RELEASED -> pilot.done() ? pilot.stop() : null;
                case DRIVER_LEFT -> null;
            });
        }

        @Override
        public void follow(@NotNull DriveGuide guide) {
            RoadRoute next = guide.route();
            if (next == route) {
                return;
            }
            if (next != null) {
                route = next;
                pilot.reroute(next, guide.along(), facing(vehicle));
                if (recording != null) {
                    recording.route(roads(next), guide.along());
                }
            } else if (guide.state() == DrivePolicy.State.NO_ROUTE || guide.state() == DrivePolicy.State.OFF_NETWORK) {
                pilot.finish(Stop.LOST);
            }
        }

        @Override
        public void finish(@NotNull Stop why) {
            pilot.finish(why);
        }

        @Override
        public void release() {
            vehicle.releaseAutopilot();
        }

        @Override
        public long takeNanos() {
            long taken = nanos;
            nanos = 0;
            return taken;
        }
    }

    /** Anyone on foot or any creature, and boats and minecarts. Armour stands are what vehicles are built on. */
    private static boolean isInTheWay(@NotNull Entity entity) {
        return (entity instanceof LivingEntity || entity instanceof Vehicle) && !(entity instanceof ArmorStand)
                && !entity.isInsideVehicle()
                && !(entity instanceof Player player && player.getGameMode() == GameMode.SPECTATOR);
    }
}
