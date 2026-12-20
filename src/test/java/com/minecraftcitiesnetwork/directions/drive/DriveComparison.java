package com.minecraftcitiesnetwork.directions.drive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * How far {@link SimulatedVehicle} is from a recorded drive. From each tick it is given the controls the autopilot
 * gave, and where it then has the vehicle is compared with where it was. Run it with {@code ./gradlew compareDrive}.
 */
final class DriveComparison {
    private static final Logger LOGGER = Logger.getLogger(DriveComparison.class.getName());
    static final int DRIFT_TICKS = 20;
    private static final double BRAKING = 3.5;
    private static final int SHOWN = 15;

    /** What the simulator had wrong one tick on: blocks, degrees, and blocks a tick. */
    record Miss(int tick, double place, double turn, double speed) {
    }

    private final RecordedDrive drive;
    private final double maxSpeed;
    private final List<Miss> misses = new ArrayList<>();
    private final List<Double> drifts = new ArrayList<>();

    private DriveComparison(RecordedDrive drive, double maxSpeed) {
        this.drive = drive;
        this.maxSpeed = maxSpeed;
    }

    /** @param maxSpeed the vehicle's own, which the autopilot drives it at a share of */
    static DriveComparison of(RecordedDrive drive, double maxSpeed) {
        DriveComparison comparison = new DriveComparison(drive, maxSpeed);
        List<DriveRecording.Tick> ticks = drive.ticks();
        for (int i = 1; i + 1 < ticks.size(); i++) {
            DriveRecording.Tick next = ticks.get(i + 1);
            SimulatedVehicle car = comparison.simulated(i, 1);
            comparison.misses.add(new Miss(i, car.at.distanceTo(next.at().x(), next.at().z()),
                    Math.abs(between(car.yaw, next.yaw())), Math.abs(car.speed - next.speed())));
            if (i + DRIFT_TICKS < ticks.size()) {
                Point then = ticks.get(i + DRIFT_TICKS).at();
                comparison.drifts.add(comparison.simulated(i, DRIFT_TICKS).at.distanceTo(then.x(), then.z()));
            }
        }
        return comparison;
    }

    /** The vehicle that many ticks after one of the drive, by the simulator. */
    private SimulatedVehicle simulated(int from, int ticks) {
        AutopilotVehicle vehicle = drive.vehicle();
        SimulatedVehicle car = new SimulatedVehicle(maxSpeed, vehicle.braking() / BRAKING, vehicle.ahead());
        DriveRecording.Tick start = drive.ticks().get(from);
        car.resume(start.at(), start.yaw(), start.speed(), between(drive.ticks().get(from - 1).yaw(), start.yaw()));
        for (int i = from; i < from + ticks; i++) {
            car.tick(drive.ticks().get(i).controls());
        }
        return car;
    }

    private static double between(double yaw, double next) {
        return Math.IEEEremainder(next - yaw, 360);
    }

    double worst(ToDoubleFunction<Miss> of) {
        return misses.stream().mapToDouble(of).max().orElse(0);
    }

    double worstDrift() {
        return drifts.stream().mapToDouble(Double::doubleValue).max().orElse(0);
    }

    private static String spread(Stream<Double> values) {
        List<Double> sorted = values.sorted().toList();
        if (sorted.isEmpty()) {
            return "nothing to compare";
        }
        return String.format(Locale.ROOT, "half within %.4f, 95%% within %.4f, at most %.4f", sorted.get(sorted.size() / 2),
                sorted.get(sorted.size() * 95 / 100), sorted.getLast());
    }

    private String describe() {
        List<String> lines = new ArrayList<>();
        List<DriveRecording.Tick> ticks = drive.ticks();
        lines.add(drive.vehicle().toString());
        lines.add(ticks.size() + " ticks");
        lines.add("One tick on, the simulator is out by:");
        lines.add("  place, blocks:       " + spread(misses.stream().map(Miss::place)));
        lines.add("  facing, degrees:     " + spread(misses.stream().map(Miss::turn)));
        lines.add("  speed, blocks/tick:  " + spread(misses.stream().map(Miss::speed)));
        lines.add(DRIFT_TICKS + " ticks on:  place:  " + spread(drifts.stream()));
        lines.add("The vehicle was off its line by: "
                + spread(ticks.stream().map(tick -> tick.lane().distanceTo(tick.at().x(), tick.at().z()))));
        lines.add("Where the simulator is furthest out:");
        misses.stream().sorted(Comparator.comparingDouble(Miss::place).reversed()).limit(SHOWN)
                .sorted(Comparator.comparingInt(Miss::tick)).forEach(miss -> {
                    DriveRecording.Tick tick = ticks.get(miss.tick());
                    lines.add(String.format(Locale.ROOT, "  tick %d at %.1f, %.1f, %.1f %s: speed %.3f, then %.3f; throttle %.0f,"
                                    + " steer %.2f; out by %.3f blocks, %.2f degrees", miss.tick(), tick.at().x(),
                            tick.at().y(), tick.at().z(), tick.doing(), tick.speed(), ticks.get(miss.tick() + 1).speed(),
                            tick.controls().throttle(), tick.controls().steer(), miss.place(), miss.turn()));
                });
        return String.join("\n", lines);
    }

    /** The share of its top speed the autopilot may use, then a recording or a folder of them, for its newest. */
    public static void main(String[] args) throws IOException {
        Path file = Path.of(args[1]);
        if (Files.isDirectory(file)) {
            try (Stream<Path> files = Files.list(file)) {
                file = files.filter(each -> each.toString().endsWith(".csv")).max(Comparator.naturalOrder())
                        .orElseThrow(() -> new IOException("No drives recorded in " + args[1]));
            }
        }
        RecordedDrive drive = RecordedDrive.read(file);
        LOGGER.info(file + "\n" + of(drive, drive.vehicle().speed() / Double.parseDouble(args[0])).describe());
    }
}
