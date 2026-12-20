package com.minecraftcitiesnetwork.directions.navigation;

import java.util.function.Supplier;
import com.minecraftcitiesnetwork.directions.walk.Goal;
import com.minecraftcitiesnetwork.directions.drive.AutopilotRequest;
import com.minecraftcitiesnetwork.directions.drive.DriveCues;
import net.kyori.adventure.text.Component;
import com.minecraftcitiesnetwork.directions.DirectionsPlugin;
import com.minecraftcitiesnetwork.directions.drive.TravelMode;
import com.minecraftcitiesnetwork.directions.drive.bukkit.DriveGuide;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkGuide;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

final class Session implements SessionView {
    private final DirectionsPlugin plugin;
    private final UUID playerId;
    private final List<Leg> legs;
    private int index;
    private final List<ItemDisplay> arrowBlocks;
    private final boolean gps;
    private int upcomingHintSentForIndex;
    private @Nullable WalkGuide guide;
    private int guideLeg = -1;
    private @Nullable DriveGuide driveGuide;
    private TravelMode mode = TravelMode.ON_FOOT;
    private @Nullable Vector arrowPointing;
    private @Nullable TextDisplay arrowLabel;
    private @Nullable Object labelKey;
    private @Nullable Component label;
    private @Nullable Component shownLabel;
    private @Nullable Vector drawnPointing;
    private @Nullable Vector drawnLooking;
    private @Nullable Goal goal;
    private int goalLeg = -1;
    private final DriveCues cues = new DriveCues();
    private @Nullable AutopilotRequest autopilotRequest;

    Session(@NotNull DirectionsPlugin plugin, @NotNull UUID playerId, @NotNull List<Leg> legs, int index,
            @NotNull List<ItemDisplay> arrowBlocks, boolean gps) {
        this.plugin = plugin;
        this.playerId = playerId;
        this.legs = List.copyOf(legs);
        this.index = index;
        this.arrowBlocks = arrowBlocks;
        this.gps = gps;
        this.upcomingHintSentForIndex = -1;
    }

    boolean gps() {
        return gps;
    }

    @NotNull UUID playerId() {
        return playerId;
    }

    @NotNull DirectionsPlugin plugin() {
        return plugin;
    }

    @NotNull List<ItemDisplay> arrowBlocks() {
        return arrowBlocks;
    }

    /** Which way the arrow points now, or null before it is first drawn. */
    @Nullable Vector arrowPointing() {
        return arrowPointing;
    }

    void setArrowPointing(@NotNull Vector arrowPointing) {
        this.arrowPointing = arrowPointing;
    }

    /** The distance label under the arrow, or null while none is spawned. */
    @Nullable TextDisplay arrowLabel() {
        return arrowLabel;
    }

    void setArrowLabel(@Nullable TextDisplay arrowLabel) {
        this.arrowLabel = arrowLabel;
        this.shownLabel = null;
    }

    /** The label for what {@code key} describes, written again only when that changes. */
    @NotNull Component label(@NotNull Object key, @NotNull Supplier<Component> write) {
        if (label == null || !key.equals(labelKey)) {
            label = write.get();
            labelKey = key;
        }
        return label;
    }

    /** Whether the label's entity must be given this text. Compares instances: {@link #label} keeps them. */
    boolean showLabel(@NotNull Component text) {
        boolean changed = text != shownLabel;
        shownLabel = text;
        return changed;
    }

    /**
     * Where to draw the arrow pointing, given where it should: the same as last time when the difference
     * could not be seen, which saves sending it.
     */
    @NotNull Vector drawnPointing(@NotNull Vector pointing) {
        drawnPointing = ArrowShape.settle(drawnPointing, pointing);
        return drawnPointing;
    }

    /** As {@link #drawnPointing(Vector)}, for where the player looks. */
    @NotNull Vector drawnLooking(@NotNull Vector looking) {
        drawnLooking = ArrowShape.settle(drawnLooking, looking);
        return drawnLooking;
    }

    /** The current leg's goal, worked out once for each leg. */
    @Nullable Goal goal(@NotNull Supplier<Goal> find) {
        if (goal == null || goalLeg != index) {
            goal = find.get();
            goalLeg = index;
        }
        return goal;
    }

    /** Set while the driver waits for autopilot to start. */
    @Nullable AutopilotRequest autopilotRequest() {
        return autopilotRequest;
    }

    void setAutopilotRequest(@Nullable AutopilotRequest autopilotRequest) {
        this.autopilotRequest = autopilotRequest;
    }

    @NotNull DriveCues cues() {
        return cues;
    }

    int index() {
        return index;
    }

    int upcomingHintSentForIndex() {
        return upcomingHintSentForIndex;
    }

    void setUpcomingHintSentForIndex(int idx) {
        this.upcomingHintSentForIndex = idx;
    }

    @Nullable Leg currentLeg() {
        return legAt(index);
    }

    @Nullable Waypoint currentWaypoint() {
        return targetAt(index);
    }

    @Nullable Waypoint nextWaypoint() {
        return targetAt(index + 1);
    }

    @Nullable Waypoint nextWaypointAfterNext() {
        return targetAt(index + 2);
    }

    @Override
    public @Nullable Waypoint previousWaypoint() {
        return targetAt(index - 1);
    }

    @Nullable WalkGuide guide() {
        return guide;
    }

    int guideLeg() {
        return guideLeg;
    }

    void setGuide(@NotNull WalkGuide guide, int leg) {
        this.guide = guide;
        this.guideLeg = leg;
    }

    @Nullable DriveGuide driveGuide() {
        return driveGuide;
    }

    void setDriveGuide(@NotNull DriveGuide driveGuide) {
        this.driveGuide = driveGuide;
    }

    @NotNull TravelMode mode() {
        return mode;
    }

    /** Changing how the player travels forgets the guide for the old way. */
    void setMode(@NotNull TravelMode mode) {
        if (mode != this.mode) {
            clearGuide();
            this.mode = mode;
            this.autopilotRequest = null;
        }
    }

    void clearGuide() {
        this.guide = null;
        this.driveGuide = null;
        this.goal = null;
        this.label = null;
        this.guideLeg = -1;
    }

    void advance() {
        index++;
    }

    private @Nullable Leg legAt(int i) {
        if (i < 0 || i >= legs.size()) {
            return null;
        }
        return legs.get(i);
    }

    private @Nullable Waypoint targetAt(int i) {
        Leg leg = legAt(i);
        return leg == null ? null : leg.target();
    }
}
