package com.minecraftcitiesnetwork.directions.navigation;

import com.minecraftcitiesnetwork.directions.DirectionsPlugin;
import com.minecraftcitiesnetwork.directions.drive.TravelMode;
import com.minecraftcitiesnetwork.directions.drive.bukkit.DriveGuide;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkGuide;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Vector;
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

    Session(DirectionsPlugin plugin, UUID playerId, List<Leg> legs, int index, List<ItemDisplay> arrowBlocks, boolean gps) {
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

    UUID playerId() {
        return playerId;
    }

    DirectionsPlugin plugin() {
        return plugin;
    }

    List<ItemDisplay> arrowBlocks() {
        return arrowBlocks;
    }

    /** Which way the arrow points now, or null before it is first drawn. */
    @Nullable Vector arrowPointing() {
        return arrowPointing;
    }

    void setArrowPointing(Vector arrowPointing) {
        this.arrowPointing = arrowPointing;
    }

    /** The distance label under the arrow, or null while none is spawned. */
    @Nullable TextDisplay arrowLabel() {
        return arrowLabel;
    }

    void setArrowLabel(@Nullable TextDisplay arrowLabel) {
        this.arrowLabel = arrowLabel;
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

    void setGuide(WalkGuide guide, int leg) {
        this.guide = guide;
        this.guideLeg = leg;
    }

    @Nullable DriveGuide driveGuide() {
        return driveGuide;
    }

    void setDriveGuide(DriveGuide driveGuide) {
        this.driveGuide = driveGuide;
    }

    TravelMode mode() {
        return mode;
    }

    /** Changing how the player travels forgets the guide for the old way. */
    void setMode(TravelMode mode) {
        if (mode != this.mode) {
            clearGuide();
            this.mode = mode;
        }
    }

    void clearGuide() {
        this.guide = null;
        this.driveGuide = null;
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
