package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.DriveCues;
import com.minecraftcitiesnetwork.directions.drive.Bearing;
import com.minecraftcitiesnetwork.directions.drive.Distances;
import com.minecraftcitiesnetwork.directions.drive.DriveReadout;
import com.minecraftcitiesnetwork.directions.drive.Turn;
import com.minecraftcitiesnetwork.directions.i18n.LangService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/** Writes what a driver reads, under the arrow and in chat, from lang.yml. */
public final class DriveLabel {
    private static final String KEYS = "driving.";
    private static final String CHAT = KEYS + "chat.";
    private static final double NOW = 10;

    private final LangService lang;

    public DriveLabel(@NotNull LangService lang) {
        this.lang = lang;
    }

    /**
     * @param readout anything but STRAIGHT, which has the ordinary label
     * @param stop    the destination's name, as {@code <stop>}
     */
    public @NotNull Component text(@NotNull DriveReadout readout, @NotNull TagResolver stop) {
        String layout = readout.kind() == DriveReadout.Kind.ARRIVING ? "label-end" : "label";
        return lang.message(KEYS + layout, Placeholder.component("line", line(readout)), stop,
                distance("left", readout.left()));
    }

    /** How far up or down the destination is, or nothing for 0. */
    public @NotNull Component height(int blocks) {
        if (blocks == 0) {
            return Component.empty();
        }
        return lang.message(KEYS + (blocks > 0 ? "up" : "down"),
                Placeholder.unparsed("blocks", String.valueOf(Math.abs(blocks))));
    }

    /** What to say in chat. */
    public @NotNull Component chat(DriveCues.@NotNull Cue cue, @NotNull TagResolver stop) {
        TagResolver prefix = Placeholder.parsed("prefix", lang.raw("prefix"));
        return switch (cue) {
            case DriveCues.Cue.Route route -> lang.message(CHAT + (route.first() ? "route" : "new-route"), prefix, stop,
                    distance("distance", route.route().length()));
            case DriveCues.Cue.Coming coming -> lang.message(CHAT + (coming.distance() < NOW ? "now" : "coming"), prefix,
                    turn(coming.turn()), distance("distance", coming.distance()));
            case DriveCues.Cue.Arriving arriving -> lang.message(CHAT + "arriving", prefix, stop,
                    Placeholder.component("side", side(arriving.bearing(), arriving.distance())));
        };
    }

    private @NotNull Component line(@NotNull DriveReadout readout) {
        TagResolver distance = distance("distance", readout.distance());
        return switch (readout.kind()) {
            case STRAIGHT -> Component.empty();
            case HEAD_TO_ROAD -> lang.message(KEYS + "head-to-road", distance);
            case CONTINUE -> lang.message(KEYS + "continue", distance);
            case TURN_IN -> lang.message(KEYS + "turn-in", turn(readout.turn()), distance);
            case TURN_NOW -> lang.message(KEYS + "turn-now", turn(readout.turn()));
            case ARRIVING -> side(readout.bearing(), readout.distance());
        };
    }

    private @NotNull TagResolver turn(@NotNull Turn turn) {
        return Placeholder.component("turn", lang.message(KEYS + "turn." + turn.kind().key(),
                Placeholder.unparsed("exit", String.valueOf(turn.exit()))));
    }

    private @NotNull Component side(@NotNull Bearing bearing, double distance) {
        return lang.message(KEYS + "side." + bearing.name().toLowerCase(Locale.ROOT), distance("distance", distance));
    }

    private static @NotNull TagResolver distance(@NotNull String name, double blocks) {
        return Placeholder.unparsed(name, Distances.text(blocks));
    }
}
