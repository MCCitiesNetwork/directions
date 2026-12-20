package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.DriveCues;
import com.minecraftcitiesnetwork.directions.drive.Bearing;
import com.minecraftcitiesnetwork.directions.drive.Distances;
import com.minecraftcitiesnetwork.directions.drive.DriveReadout;
import com.minecraftcitiesnetwork.directions.drive.Turn;
import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.Replies;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;

/** Writes what a driver reads, under the arrow and in chat, from messages.yml. */
public final class DriveLabel {
    private static final double NOW = 10;

    private final MessageContainer messages;

    public DriveLabel(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    /**
     * @param readout anything but STRAIGHT, which has the ordinary label
     * @param stop    the destination's name, as {@code <stop>}
     */
    public @NotNull Component text(@NotNull DriveReadout readout, @NotNull TagResolver stop) {
        String layout = readout.kind() == DriveReadout.Kind.ARRIVING ? MessageKeys.DRIVING_LABEL_END : MessageKeys.DRIVING_LABEL;
        return messages.messageFor(layout, MessageContainer.markup("line", line(readout)), stop,
                distance("left", readout.left()));
    }

    /** How far up or down the destination is, or nothing for 0. */
    public @NotNull Component height(int blocks) {
        if (blocks == 0) {
            return Component.empty();
        }
        String key = switch (blocks) {
            case 1 -> MessageKeys.DRIVING_UP_ONE;
            case -1 -> MessageKeys.DRIVING_DOWN_ONE;
            default -> blocks > 0 ? MessageKeys.DRIVING_UP : MessageKeys.DRIVING_DOWN;
        };
        return messages.messageFor(key,
                MessageContainer.value("blocks", String.valueOf(Math.abs(blocks))));
    }

    /** What to say in chat. */
    public @NotNull Component chat(DriveCues.@NotNull Cue cue, @NotNull TagResolver stop) {
        return switch (cue) {
            case DriveCues.Cue.Route route -> messages.messageFor(
                    route.first() ? MessageKeys.DRIVING_CHAT_ROUTE : MessageKeys.DRIVING_CHAT_NEW_ROUTE, stop,
                    distance("distance", route.route().length()));
            case DriveCues.Cue.Coming coming -> messages.messageFor(
                    coming.distance() < NOW ? MessageKeys.DRIVING_CHAT_NOW : MessageKeys.DRIVING_CHAT_COMING,
                    turn(coming.turn()), distance("distance", coming.distance()));
            case DriveCues.Cue.Arriving arriving -> messages.messageFor(MessageKeys.DRIVING_CHAT_ARRIVING, stop,
                    MessageContainer.markup("side", side(arriving.bearing(), arriving.distance())));
        };
    }

    private @NotNull Component line(@NotNull DriveReadout readout) {
        TagResolver distance = distance("distance", readout.distance());
        return switch (readout.kind()) {
            case STRAIGHT -> Component.empty();
            case HEAD_TO_ROAD -> messages.messageFor(MessageKeys.DRIVING_HEAD_TO_ROAD, distance);
            case CONTINUE -> messages.messageFor(MessageKeys.DRIVING_CONTINUE, distance);
            case TURN_IN -> messages.messageFor(MessageKeys.DRIVING_TURN_IN, turn(readout.turn()), distance);
            case TURN_NOW -> messages.messageFor(MessageKeys.DRIVING_TURN_NOW, turn(readout.turn()));
            case ARRIVING -> side(readout.bearing(), readout.distance());
        };
    }

    private @NotNull TagResolver turn(@NotNull Turn turn) {
        return MessageContainer.markup("turn", messages.messageFor(Replies.turn(turn.kind()),
                MessageContainer.value("exit", String.valueOf(turn.exit()))));
    }

    private @NotNull Component side(@NotNull Bearing bearing, double distance) {
        return messages.messageFor(Replies.side(bearing), distance("distance", distance));
    }

    private @NotNull TagResolver distance(@NotNull String name, double blocks) {
        Distances.Rounded rounded = Distances.round(blocks);
        return MessageContainer.markup(name, messages.messageFor(
                rounded.kilometres() ? MessageKeys.DRIVING_KILOMETRES : MessageKeys.DRIVING_METRES,
                MessageContainer.value("amount", rounded.amount())));
    }
}
