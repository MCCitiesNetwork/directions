package com.minecraftcitiesnetwork.directions.drive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Records autopilots' drives, one file each, and keeps the newest. One thread, other than the writing. */
public final class DriveRecordings {
    static final int KEPT = 20;
    private static final String ENDING = ".csv";
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss.SSS", Locale.ROOT);
    private static final long FINISH_SECONDS = 5;

    private final Path folder;
    private final BooleanSupplier on;
    private final Executor files;
    private final Consumer<String> warn;
    private CompletableFuture<Void> lastWrite = CompletableFuture.completedFuture(null);

    /**
     * @param on    whether to record a drive that starts now
     * @param files where to write. It must do one thing at a time, in order
     * @param warn  told on that thread when a drive cannot be written
     */
    public DriveRecordings(@NotNull Path folder, @NotNull BooleanSupplier on, @NotNull Executor files,
            @NotNull Consumer<String> warn) {
        this.folder = folder;
        this.on = on;
        this.files = files;
        this.warn = warn;
    }

    /** A recording of a drive that starts now, or null while they are off. */
    public @Nullable DriveRecording start(@NotNull String world, @NotNull AutopilotVehicle vehicle) {
        if (!on.getAsBoolean()) {
            return null;
        }
        Path file = folder.resolve(NAME.format(LocalDateTime.now()) + ENDING);
        AtomicBoolean failed = new AtomicBoolean();
        return new DriveRecording(world, vehicle,
                lines -> lastWrite = CompletableFuture.runAsync(() -> write(file, lines, failed), files));
    }

    /** Waits for what is yet to be written, for when the server stops. */
    public void finish() {
        try {
            lastWrite.get(FINISH_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            warn.accept("The end of an autopilot's drive was not recorded: " + e);
        }
    }

    private void write(@NotNull Path file, @NotNull List<Supplier<String>> lines, @NotNull AtomicBoolean failed) {
        if (failed.get()) {
            return;
        }
        try {
            boolean fresh = Files.notExists(file);
            Files.createDirectories(folder);
            Files.write(file, lines.stream().map(Supplier::get).toList(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            if (fresh) {
                removeOldest();
            }
        } catch (IOException e) {
            failed.set(true);
            warn.accept("Could not record an autopilot's drive in " + file + ": " + e);
        }
    }

    private void removeOldest() throws IOException {
        List<Path> recorded;
        try (Stream<Path> all = Files.list(folder)) {
            // By name, which is by time.
            recorded = all.filter(file -> file.getFileName().toString().endsWith(ENDING)).sorted().toList();
        }
        for (Path old : recorded.subList(0, Math.max(0, recorded.size() - KEPT))) {
            Files.delete(old);
        }
    }
}
