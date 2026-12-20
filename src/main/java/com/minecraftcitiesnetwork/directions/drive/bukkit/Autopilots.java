package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Refusal;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Stop;
import com.minecraftcitiesnetwork.directions.drive.DriveRecordings;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Puts an autopilot at the controls of a vehicle. Names none of the Vehicles plugin's types, so that it loads
 * without that plugin, or with a version too old to have autopilots. Main thread only.
 */
public interface Autopilots {
    /** One vehicle driving itself. */
    interface Drive {
        /** Keeps to the guide's route, which may have changed. Call it each tick there is a guide. */
        void follow(@NotNull DriveGuide guide);

        /** Brakes to a standstill, then gives the controls back. */
        void finish(@NotNull Stop why);

        /** Gives the controls back now. */
        void release();

        /** The time it has taken since this was last asked, in nanoseconds. */
        long takeNanos();
    }

    /** Whether the player is at the wheel of a vehicle that may drive itself. */
    boolean allowed(@NotNull Player player);

    /** Why the player's vehicle cannot take the guide's route now, or null when it can. */
    @Nullable Refusal refusal(@NotNull Player player, @NotNull DriveGuide guide);

    /**
     * Only when {@link #refusal} is null.
     *
     * @param ended told once why it stopped, or null if it was released or the driver got out
     * @return null if the Vehicles plugin would not have it
     */
    @Nullable Drive start(@NotNull Player player, @NotNull DriveGuide guide, Consumer<@Nullable Stop> ended);

    /**
     * For this server, or null when its Vehicles plugin cannot do it. Only call it when that plugin is enabled.
     *
     * @param searches   where to search for ways past what stands on the road
     * @param recordings records their drives
     */
    static @Nullable Autopilots find(@NotNull Executor searches, @NotNull DriveRecordings recordings) {
        try {
            Class.forName("com.minecraftcitiesnetwork.vehicles.api.Autopilot", false, Autopilots.class.getClassLoader());
            return new VehicleAutopilots(searches, recordings);
        } catch (ClassNotFoundException | LinkageError tooOld) {
            return null;
        }
    }
}
