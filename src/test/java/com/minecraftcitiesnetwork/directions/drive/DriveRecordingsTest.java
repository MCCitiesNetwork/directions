package com.minecraftcitiesnetwork.directions.drive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DriveRecordingsTest {
    private static final AutopilotVehicle CAR = new AutopilotVehicle(0.9, 8, 0.07, 1.45, 1.4, 0.7);
    private static final DriveRecording.Tick TICK = new DriveRecording.Tick(new Point(10.5, 64, -3.25), 91.5, 0.4,
            new AutopilotControls(1, -0.25), Double.POSITIVE_INFINITY, 8, 12.5, new Point(10, 64, -3), 30, DriveAutopilot.Doing.DRIVING);

    @TempDir
    Path folder;
    private final List<String> warnings = new ArrayList<>();
    private boolean on = true;

    private DriveRecordings recordings() {
        return new DriveRecordings(folder.resolve("drives"), () -> on, Runnable::run, warnings::add);
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> files = Files.list(folder.resolve("drives"))) {
            return files.sorted().toList();
        }
    }

    @Test
    void whatIsRecordedIsReadBack() throws IOException {
        DriveRecording recording = recordings().start("overworld", CAR);
        recording.route("12+ 7-", 3.5);
        recording.add(TICK);
        recording.end("STUCK");

        RecordedDrive read = RecordedDrive.read(files().getFirst());
        Assertions.assertEquals(CAR, read.vehicle());
        Assertions.assertEquals(List.of(TICK), read.ticks());
        List<String> lines = Files.readAllLines(files().getFirst());
        Assertions.assertTrue(lines.contains("# world overworld"), lines.toString());
        Assertions.assertTrue(lines.contains("# route 12+ 7- from 3.5"), lines.toString());
        Assertions.assertEquals("# ended STUCK", lines.getLast());
    }

    @Test
    void aLongDriveIsWrittenAsItGoes() throws IOException {
        DriveRecording recording = recordings().start("overworld", CAR);
        for (int i = 0; i < DriveRecording.WRITE_EVERY; i++) {
            recording.add(TICK);
        }
        Assertions.assertEquals(DriveRecording.WRITE_EVERY, RecordedDrive.read(files().getFirst()).ticks().size());
    }

    @Test
    void nothingIsWrittenWhileItIsOff() {
        on = false;
        Assertions.assertNull(recordings().start("overworld", CAR));
        Assertions.assertFalse(Files.exists(folder.resolve("drives")));
    }

    @Test
    void onlyTheNewestAreKept() throws IOException {
        Files.createDirectories(folder.resolve("drives"));
        for (int i = 0; i < DriveRecordings.KEPT; i++) {
            Files.writeString(folder.resolve("drives").resolve("2020-01-01T00-00-00.%03d.csv".formatted(i)), "");
        }
        Files.writeString(folder.resolve("drives").resolve("notes.txt"), "mine");
        recordings().start("overworld", CAR).end("ARRIVED");
        List<String> names = files().stream().map(file -> file.getFileName().toString()).toList();
        Assertions.assertEquals(DriveRecordings.KEPT + 1, names.size());
        Assertions.assertFalse(names.contains("2020-01-01T00-00-00.000.csv"));
        Assertions.assertTrue(names.contains("notes.txt"));
    }

    @Test
    void aFolderThatCannotBeWrittenIsSaidOnce() throws IOException {
        Files.writeString(folder.resolve("drives"), "a file");
        DriveRecording recording = recordings().start("overworld", CAR);
        for (int i = 0; i < 3 * DriveRecording.WRITE_EVERY; i++) {
            recording.add(TICK);
        }
        recording.end("ARRIVED");
        Assertions.assertEquals(1, warnings.size());
    }

    @Test
    void stoppingWaitsForWhatIsYetToBeWritten() throws IOException {
        Deque<Runnable> waiting = new ArrayDeque<>();
        DriveRecordings recordings = new DriveRecordings(folder.resolve("drives"), () -> true, waiting::add, warnings::add);
        recordings.start("overworld", CAR).end("ARRIVED");
        Thread writer = new Thread(() -> waiting.forEach(Runnable::run));
        writer.start();
        recordings.finish();
        Assertions.assertEquals("# ended ARRIVED", Files.readAllLines(files().getFirst()).getLast());
    }
}
