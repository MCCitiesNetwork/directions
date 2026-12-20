package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DriveComparisonTest {
    private static final double ACCELERATION = 0.02;
    private static final double MAX_SPEED = 1.2;
    private static final AutopilotVehicle CAR = new AutopilotVehicle(MAX_SPEED, 8, ACCELERATION * 3.5, 1.45, 1.45, 0.7);

    /** A drive with bends either way, by a car that moves {@code slip} further each tick than the simulator has it. */
    private static List<DriveRecording.Tick> drive(double slip) {
        SimulatedVehicle car = new SimulatedVehicle(MAX_SPEED, ACCELERATION, 1.45);
        car.put(new Point(0, 64, 0), new Point(0, 0, 1));
        List<DriveRecording.Tick> ticks = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            AutopilotControls controls = new AutopilotControls(i % 50 < 35 ? 1 : -1, Math.sin(i / 12.0));
            ticks.add(new DriveRecording.Tick(car.at, car.yaw, car.speed, controls, 100, 8, 0, car.at, 100,
                    DriveAutopilot.Doing.DRIVING));
            car.tick(controls);
            car.at = new Point(car.at.x() + slip, car.at.y(), car.at.z());
        }
        return ticks;
    }

    @Test
    void theSimulatorAgreesWithItself() {
        DriveComparison comparison = DriveComparison.of(new RecordedDrive(CAR, drive(0)), MAX_SPEED);
        Assertions.assertEquals(0, comparison.worst(DriveComparison.Miss::place), 1e-6);
        Assertions.assertEquals(0, comparison.worst(DriveComparison.Miss::turn), 1e-6);
        Assertions.assertEquals(0, comparison.worst(DriveComparison.Miss::speed), 1e-6);
        Assertions.assertEquals(0, comparison.worstDrift(), 1e-6);
    }

    @Test
    void aCarThatSlidesIsFoundOut() {
        DriveComparison comparison = DriveComparison.of(new RecordedDrive(CAR, drive(0.05)), MAX_SPEED);
        Assertions.assertEquals(0.05, comparison.worst(DriveComparison.Miss::place), 1e-6);
        Assertions.assertEquals(0.05 * DriveComparison.DRIFT_TICKS, comparison.worstDrift(), 1e-6);
    }
}
