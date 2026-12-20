package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;

/**
 * What one autopilot saw and did at each tick of a drive, to replay it later. A file of comma-separated rows, with
 * what is not a tick in lines that start with {@code #}. It does not say who drove. One thread.
 */
public final class DriveRecording {
    /**
     * @param at       where the vehicle was as the tick began
     * @param yaw      the way it faced, in degrees
     * @param speed    blocks a tick, below 0 backwards
     * @param controls what the autopilot then asked for, which shows in the next tick
     * @param clear    how far its nose could go before it met a vehicle or someone
     * @param behind   how far its tail could
     * @param along    how far along the line it planned the vehicle was
     * @param lane     the point of that line it was nearest to
     * @param wall     how far along the line the vehicle no longer fits
     */
    public record Tick(@NotNull Point at, double yaw, double speed, @NotNull AutopilotControls controls, double clear,
                       double behind, double along, @NotNull Point lane, double wall, @NotNull DriveAutopilot.Doing doing) {
        private @NotNull String row() {
            StringBuilder row = new StringBuilder();
            for (double figure : new double[] {at.x(), at.y(), at.z(), yaw, speed, controls.throttle(), controls.steer(),
                    clear, behind, along, lane.x(), lane.y(), lane.z(), wall}) {
                row.append(Double.isInfinite(figure) ? figure : Math.round(figure * PRECISION) / PRECISION).append(',');
            }
            return row.append(doing).toString();
        }
    }

    static final String COLUMNS = "tick,x,y,z,yaw,speed,throttle,steer,clear,behind,along,lane_x,lane_y,lane_z,wall,doing";
    /** Ticks between writes, so that a crash of the server loses no more than these. */
    static final int WRITE_EVERY = 100;
    private static final double PRECISION = 1e6;

    /** Takes the lines, to be made into text and written on another thread. */
    private final Consumer<List<Supplier<String>>> writer;
    private List<Supplier<String>> lines = new ArrayList<>();
    private int ticks;

    DriveRecording(@NotNull String world, @NotNull AutopilotVehicle vehicle,
            @NotNull Consumer<List<Supplier<String>>> writer) {
        this.writer = writer;
        lines.add(() -> "# world " + world);
        lines.add(() -> "# vehicle speed=" + vehicle.speed() + " turn-rate=" + vehicle.turnRate() + " braking="
                + vehicle.braking() + " ahead=" + vehicle.ahead() + " behind=" + vehicle.behind() + " half-width="
                + vehicle.halfWidth());
        lines.add(() -> COLUMNS);
    }

    /** The route from here on: the numbers of its roads, with + or - for the way along each. */
    public void route(@NotNull String roads, double from) {
        lines.add(() -> "# route " + roads + " from " + from);
    }

    public void add(@NotNull Tick tick) {
        int number = ticks++;
        lines.add(() -> number + "," + tick.row());
        if (ticks % WRITE_EVERY == 0) {
            write();
        }
    }

    public void end(@NotNull String why) {
        lines.add(() -> "# ended " + why);
        write();
    }

    private void write() {
        writer.accept(lines);
        lines = new ArrayList<>();
    }
}
