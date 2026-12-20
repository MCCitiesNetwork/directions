package com.minecraftcitiesnetwork.directions.i18n;

import com.minecraftcitiesnetwork.directions.config.DirectionsSettings;
import com.minecraftcitiesnetwork.directions.drive.Bearing;
import com.minecraftcitiesnetwork.directions.drive.AutopilotRequest;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot;
import com.minecraftcitiesnetwork.directions.drive.TurnKind;
import com.minecraftcitiesnetwork.directions.navigation.Heading;
import com.minecraftcitiesnetwork.directions.navigation.Waypoint;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;

/** What goes into the messages: the names of places and lines, and the key for each thing that can happen. */
public final class Replies {
    private Replies() {
    }

    /** A stop, by its name in names.yml or one made from its id. */
    public static @NotNull TagResolver stop(@NotNull String tag, @NotNull DirectionsSettings settings,
            @NotNull String stopId) {
        return MessageContainer.markup(tag, settings.displayStop(stopId));
    }

    /** Lines, in alphabetical order of their ids. */
    public static @NotNull TagResolver lines(@NotNull String tag, @NotNull DirectionsSettings settings,
            @NotNull Collection<String> lineIds) {
        return MessageContainer.markup(tag, Component.join(JoinConfiguration.commas(true),
                lineIds.stream().sorted().map(settings::displayLine).toList()));
    }

    /** A destination: the region's name when it has one, otherwise its id or the coordinates. */
    public static @NotNull TagResolver place(@NotNull String tag, @NotNull DirectionsSettings settings,
            @NotNull Waypoint waypoint) {
        return switch (waypoint) {
            case Waypoint.Coordinates coordinates -> MessageContainer.value(tag, coordinates.text());
            case Waypoint.Region region -> settings.hasNamedStopDisplay(region.id())
                    ? stop(tag, settings, region.id())
                    : MessageContainer.value(tag, region.id());
        };
    }

    public static @NotNull Component stat(@NotNull MessageContainer messages, @NotNull StatLine line) {
        return messages.messageFor(line.key(), line.values().entrySet().stream()
                .map(entry -> MessageContainer.value(entry.getKey(), entry.getValue()))
                .toArray(TagResolver[]::new));
    }

    public static @NotNull String heading(@NotNull Heading heading) {
        return switch (heading) {
            case NORTH -> MessageKeys.DIRECTIONS_HEADING_NORTH;
            case NORTH_EAST -> MessageKeys.DIRECTIONS_HEADING_NORTH_EAST;
            case EAST -> MessageKeys.DIRECTIONS_HEADING_EAST;
            case SOUTH_EAST -> MessageKeys.DIRECTIONS_HEADING_SOUTH_EAST;
            case SOUTH -> MessageKeys.DIRECTIONS_HEADING_SOUTH;
            case SOUTH_WEST -> MessageKeys.DIRECTIONS_HEADING_SOUTH_WEST;
            case WEST -> MessageKeys.DIRECTIONS_HEADING_WEST;
            case NORTH_WEST -> MessageKeys.DIRECTIONS_HEADING_NORTH_WEST;
        };
    }

    public static @NotNull String turn(@NotNull TurnKind turn) {
        return switch (turn) {
            case KEEP_LEFT -> MessageKeys.DRIVING_TURN_KEEP_LEFT;
            case KEEP_RIGHT -> MessageKeys.DRIVING_TURN_KEEP_RIGHT;
            case BEAR_LEFT -> MessageKeys.DRIVING_TURN_BEAR_LEFT;
            case BEAR_RIGHT -> MessageKeys.DRIVING_TURN_BEAR_RIGHT;
            case TURN_LEFT -> MessageKeys.DRIVING_TURN_TURN_LEFT;
            case TURN_RIGHT -> MessageKeys.DRIVING_TURN_TURN_RIGHT;
            case U_TURN -> MessageKeys.DRIVING_TURN_U_TURN;
            case ROUNDABOUT -> MessageKeys.DRIVING_TURN_ROUNDABOUT;
        };
    }

    public static @NotNull String side(@NotNull Bearing bearing) {
        return switch (bearing) {
            case AHEAD -> MessageKeys.DRIVING_SIDE_AHEAD;
            case RIGHT -> MessageKeys.DRIVING_SIDE_RIGHT;
            case BEHIND -> MessageKeys.DRIVING_SIDE_BEHIND;
            case LEFT -> MessageKeys.DRIVING_SIDE_LEFT;
        };
    }

    public static @NotNull String refused(DriveAutopilot.@NotNull Refusal why) {
        return switch (why) {
            case UNAVAILABLE -> MessageKeys.DRIVING_AUTOPILOT_REFUSED_UNAVAILABLE;
            case NO_PERMISSION -> MessageKeys.DRIVING_AUTOPILOT_REFUSED_NO_PERMISSION;
            case NO_DESTINATION -> MessageKeys.DRIVING_AUTOPILOT_REFUSED_NO_DESTINATION;
            case NOT_DRIVING -> MessageKeys.DRIVING_AUTOPILOT_REFUSED_NOT_DRIVING;
            case NOT_ALLOWED -> MessageKeys.DRIVING_AUTOPILOT_REFUSED_NOT_ALLOWED;
            case CLOSE_BY -> MessageKeys.DRIVING_AUTOPILOT_REFUSED_CLOSE_BY;
            case NO_ROUTE -> MessageKeys.DRIVING_AUTOPILOT_REFUSED_NO_ROUTE;
            // Autopilot waits for this one instead of refusing.
            case OFF_ROAD -> MessageKeys.DRIVING_AUTOPILOT_WAITING_OFF_ROAD;
        };
    }

    public static @NotNull String waiting(AutopilotRequest.@NotNull Waiting what) {
        return switch (what) {
            case FOR_ROUTE -> MessageKeys.DRIVING_AUTOPILOT_WAITING_NO_ROUTE;
            case FOR_ROAD -> MessageKeys.DRIVING_AUTOPILOT_WAITING_OFF_ROAD;
            case FOR_KEYS -> MessageKeys.DRIVING_AUTOPILOT_WAITING_LET_GO;
        };
    }

    public static @NotNull String stopped(DriveAutopilot.@NotNull Stop why) {
        return switch (why) {
            case ARRIVED -> MessageKeys.DRIVING_AUTOPILOT_STOPPED_ARRIVED;
            case TURN_ROUND -> MessageKeys.DRIVING_AUTOPILOT_STOPPED_TURN_ROUND;
            case LOST -> MessageKeys.DRIVING_AUTOPILOT_STOPPED_LOST;
            case BLOCKED -> MessageKeys.DRIVING_AUTOPILOT_STOPPED_BLOCKED;
            case STUCK -> MessageKeys.DRIVING_AUTOPILOT_STOPPED_STUCK;
            case TAKEN_OVER -> MessageKeys.DRIVING_AUTOPILOT_STOPPED_TAKEN_OVER;
            case NO_ENGINE -> MessageKeys.DRIVING_AUTOPILOT_STOPPED_NO_ENGINE;
            case FAILED -> MessageKeys.DRIVING_AUTOPILOT_STOPPED_FAILED;
        };
    }
}
