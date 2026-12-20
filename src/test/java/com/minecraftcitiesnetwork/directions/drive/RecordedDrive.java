package com.minecraftcitiesnetwork.directions.drive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A drive as {@link DriveRecording} wrote it. */
record RecordedDrive(AutopilotVehicle vehicle, List<DriveRecording.Tick> ticks) {
    static RecordedDrive read(Path file) throws IOException {
        Map<String, Double> figures = new HashMap<>();
        List<DriveRecording.Tick> ticks = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.startsWith("# vehicle ")) {
                for (String figure : line.substring("# vehicle ".length()).split(" ")) {
                    String[] parts = figure.split("=");
                    figures.put(parts[0], Double.parseDouble(parts[1]));
                }
            } else if (!line.startsWith("#") && !line.equals(DriveRecording.COLUMNS)) {
                ticks.add(tick(line.split(",")));
            }
        }
        return new RecordedDrive(new AutopilotVehicle(figures.get("speed"), figures.get("turn-rate"), figures.get("braking"),
                figures.get("ahead"), figures.get("behind"), figures.get("half-width")), ticks);
    }

    private static DriveRecording.Tick tick(String[] row) {
        double[] n = new double[row.length - 1];
        for (int i = 0; i < n.length; i++) {
            n[i] = Double.parseDouble(row[i]);
        }
        return new DriveRecording.Tick(new Point(n[1], n[2], n[3]), n[4], n[5], new AutopilotControls(n[6], n[7]), n[8], n[9],
                n[10], new Point(n[11], n[12], n[13]), n[14], DriveAutopilot.Doing.valueOf(row[row.length - 1]));
    }
}
