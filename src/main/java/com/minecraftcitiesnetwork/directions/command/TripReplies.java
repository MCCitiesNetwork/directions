package com.minecraftcitiesnetwork.directions.command;

import com.minecraftcitiesnetwork.directions.DirectionsData;
import com.minecraftcitiesnetwork.directions.config.DirectionsSettings;
import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.Replies;
import com.minecraftcitiesnetwork.directions.navigation.Heading;
import com.minecraftcitiesnetwork.directions.navigation.TripResult;
import com.minecraftcitiesnetwork.directions.navigation.Waypoint;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Says in chat what came of asking for a trip. */
public final class TripReplies {
    private final MessageContainer messages;
    private final AtomicReference<DirectionsData> data;

    public TripReplies(@NotNull MessageContainer messages, @NotNull AtomicReference<DirectionsData> data) {
        this.messages = messages;
        this.data = data;
    }

    /** After /gps and /compass. */
    public void direct(@NotNull Audience player, @NotNull TripResult result) {
        lines(data.get().settings(), result).forEach(player::sendMessage);
    }

    /** After /directions and /compass transit, which first say where to. */
    public void byTransit(@NotNull Audience player, @NotNull TripResult result) {
        DirectionsSettings settings = data.get().settings();
        Waypoint destination = switch (result) {
            case TripResult.NoRegions __ -> null;
            case TripResult.NoSuchRegion __ -> null;
            case TripResult.InvalidCoordinates __ -> null;
            case TripResult.AlreadyThere there -> there.destination();
            case TripResult.Direct direct -> direct.destination();
            case TripResult.NoTransit none -> none.destination();
            case TripResult.OnFoot onFoot -> onFoot.destination();
            case TripResult.ByTransit transit -> transit.destination();
        };
        if (destination != null) {
            player.sendMessage(messages.messageFor(MessageKeys.COMMAND_STARTED_HEADER, to(settings, destination)));
        }
        direct(player, result);
    }

    private @NotNull List<Component> lines(@NotNull DirectionsSettings settings, @NotNull TripResult result) {
        return switch (result) {
            case TripResult.NoRegions __ -> List.of(messages.messageFor(MessageKeys.ERRORS_REGION_MANAGER_UNAVAILABLE));
            case TripResult.NoSuchRegion none -> List.of(messages.messageFor(MessageKeys.ERRORS_REGION_NOT_FOUND,
                    MessageContainer.value("region", none.region())));
            case TripResult.InvalidCoordinates __ -> List.of(messages.messageFor(MessageKeys.ERRORS_INVALID_COORDINATES));
            case TripResult.AlreadyThere there -> List.of(switch (there.destination()) {
                case Waypoint.Region region -> messages.messageFor(MessageKeys.ERRORS_ALREADY_IN_REGION,
                        Replies.stop("region", settings, region.id()));
                case Waypoint.Coordinates place -> messages.messageFor(MessageKeys.ERRORS_ALREADY_AT_COORDINATES,
                        to(settings, place));
            });
            case TripResult.Direct direct -> List.of(messages.messageFor(switch (direct.destination()) {
                case Waypoint.Region __ -> MessageKeys.GPS_STARTED;
                case Waypoint.Coordinates __ -> MessageKeys.COMPASS_STARTED;
            }, to(settings, direct.destination())));
            case TripResult.NoTransit none -> List.of(messages.messageFor(MessageKeys.DIRECTIONS_GPS_FALLBACK,
                    to(settings, none.destination())));
            case TripResult.OnFoot onFoot -> List.of(
                    messages.messageFor(isOne(onFoot.dx(), onFoot.dz())
                            ? MessageKeys.DIRECTIONS_DIRECT_WALK_ONE : MessageKeys.DIRECTIONS_DIRECT_WALK, step(1), to(settings, onFoot.destination()),
                            distance(onFoot.dx(), onFoot.dz()), direction(onFoot.dx(), onFoot.dz())),
                    started(settings, onFoot.destination()));
            case TripResult.ByTransit transit -> byTransit(settings, transit);
        };
    }

    private @NotNull List<Component> byTransit(@NotNull DirectionsSettings settings, TripResult.@NotNull ByTransit trip) {
        List<Component> lines = new ArrayList<>();
        lines.add(started(settings, trip.destination()));
        for (TripResult.Step step : trip.steps()) {
            TagResolver number = step(lines.size());
            lines.add(switch (step) {
                case TripResult.Step.WalkToStop walk -> messages.messageFor(MessageKeys.DIRECTIONS_WALK_TO_STOP, number,
                        Replies.stop("to", settings, walk.stop()),
                        MessageContainer.markup("hint", messages.messageFor(isOne(walk.dx(), walk.dz())
                                ? MessageKeys.DIRECTIONS_WALK_HINT_ONE : MessageKeys.DIRECTIONS_WALK_HINT,
                                distance(walk.dx(), walk.dz()), direction(walk.dx(), walk.dz()))));
                case TripResult.Step.Ride ride -> messages.messageFor(MessageKeys.DIRECTIONS_TAKE_LINE, number,
                        Replies.lines("line", settings, ride.lines()), Replies.stop("from", settings, ride.from()),
                        Replies.stop("to", settings, ride.to()));
                case TripResult.Step.WalkBetween walk -> messages.messageFor(MessageKeys.DIRECTIONS_WALK_BETWEEN_STOPS, number,
                        Replies.stop("from", settings, walk.from()), Replies.stop("to", settings, walk.to()));
                case TripResult.Step.WalkToDestination walk -> messages.messageFor(MessageKeys.DIRECTIONS_WALK_TO_DESTINATION,
                        number, Replies.stop("from", settings, walk.from()), to(settings, trip.destination()));
            });
        }
        if (trip.farStart()) {
            lines.add(messages.messageFor(MessageKeys.DIRECTIONS_WARN_START_FALLBACK));
        }
        if (trip.farDestination()) {
            lines.add(messages.messageFor(MessageKeys.DIRECTIONS_WARN_DESTINATION_FALLBACK));
        }
        String command = trip.destination().command();
        lines.add(messages.messageFor(MessageKeys.DIRECTIONS_DIRECT_ARROW, MessageContainer.value("command", command))
                .clickEvent(ClickEvent.runCommand(command)));
        return lines;
    }

    private @NotNull Component started(@NotNull DirectionsSettings settings, @NotNull Waypoint destination) {
        return messages.messageFor(MessageKeys.COMMAND_STARTED_NAVIGATION, to(settings, destination));
    }

    private static @NotNull TagResolver to(@NotNull DirectionsSettings settings, @NotNull Waypoint destination) {
        return Replies.place("destination", settings, destination);
    }

    private static @NotNull TagResolver step(int number) {
        return MessageContainer.value("step", String.valueOf(number));
    }

    private static @NotNull TagResolver distance(double dx, double dz) {
        return MessageContainer.value("distance", String.valueOf(blocks(dx, dz)));
    }

    private static boolean isOne(double dx, double dz) {
        return blocks(dx, dz) == 1;
    }

    private static long blocks(double dx, double dz) {
        return Math.round(Math.hypot(dx, dz));
    }

    private @NotNull TagResolver direction(double dx, double dz) {
        return MessageContainer.markup("direction", messages.messageFor(Replies.heading(Heading.of(dx, dz))));
    }
}
