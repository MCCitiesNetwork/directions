package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.Distances;
import com.minecraftcitiesnetwork.directions.drive.DriveReadout;
import com.minecraftcitiesnetwork.directions.drive.Turn;
import com.minecraftcitiesnetwork.directions.i18n.LangService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.Locale;

/** Writes the label under the arrow for a driver, from lang.yml. */
public final class DriveLabel {
    private static final String KEYS = "driving.";

    private final LangService lang;

    public DriveLabel(LangService lang) {
        this.lang = lang;
    }

    /**
     * @param readout anything but STRAIGHT, which has the ordinary label
     * @param stop    the destination's name, as {@code <stop>}
     */
    public Component text(DriveReadout readout, TagResolver stop) {
        String layout = readout.kind() == DriveReadout.Kind.ARRIVING ? "label-end" : "label";
        return lang.message(KEYS + layout, Placeholder.component("line", line(readout)), stop,
                distance("left", readout.left()));
    }

    /** How far up or down the destination is, or nothing for 0. */
    public Component height(int blocks) {
        if (blocks == 0) {
            return Component.empty();
        }
        return lang.message(KEYS + (blocks > 0 ? "up" : "down"),
                Placeholder.unparsed("blocks", String.valueOf(Math.abs(blocks))));
    }

    private Component line(DriveReadout readout) {
        TagResolver distance = distance("distance", readout.distance());
        return switch (readout.kind()) {
            case STRAIGHT -> Component.empty();
            case HEAD_TO_ROAD -> lang.message(KEYS + "head-to-road", distance);
            case CONTINUE -> lang.message(KEYS + "continue", distance);
            case TURN_IN -> lang.message(KEYS + "turn-in", turn(readout.turn()), distance);
            case TURN_NOW -> lang.message(KEYS + "turn-now", turn(readout.turn()));
            case ARRIVING -> lang.message(KEYS + "side." + readout.bearing().name().toLowerCase(Locale.ROOT), distance);
        };
    }

    private TagResolver turn(Turn turn) {
        return Placeholder.component("turn", lang.message(KEYS + "turn." + turn.kind().key(),
                Placeholder.unparsed("exit", String.valueOf(turn.exit()))));
    }

    private static TagResolver distance(String name, double blocks) {
        return Placeholder.unparsed(name, Distances.text(blocks));
    }
}
