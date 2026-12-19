package com.minecraftcitiesnetwork.directions.drive.bukkit;

import com.minecraftcitiesnetwork.directions.drive.RoadRoute;
import com.minecraftcitiesnetwork.directions.drive.DriveCues;
import com.minecraftcitiesnetwork.directions.drive.Bearing;
import com.minecraftcitiesnetwork.directions.drive.Distances;
import com.minecraftcitiesnetwork.directions.drive.DriveReadout;
import com.minecraftcitiesnetwork.directions.drive.Turn;
import com.minecraftcitiesnetwork.directions.i18n.LangService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Writes what a driver reads, under the arrow and in chat, from lang.yml. */
public final class DriveLabel {
    private static final String KEYS = "driving.";
    private static final String CHAT = KEYS + "chat.";
    private static final int MOST_STEPS = 8;
    private static final double NOW = 10;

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

    /** What to say in chat: one line, or the trip's first route a line for each turn. */
    public List<Component> chat(DriveCues.Cue cue, TagResolver stop) {
        TagResolver prefix = Placeholder.parsed("prefix", lang.raw("prefix"));
        return switch (cue) {
            case DriveCues.Cue.Route route when !route.first() -> List.of(lang.message(CHAT + "new-route", prefix, stop,
                    distance("distance", route.route().length())));
            case DriveCues.Cue.Route route -> steps(route.route(), prefix, stop);
            case DriveCues.Cue.Coming coming -> {
                Component said = lang.message(CHAT + (coming.distance() < NOW ? "now" : "coming"), prefix,
                        turn(coming.turn()), distance("distance", coming.distance()));
                yield List.of(coming.then() == null ? said : said.append(lang.message(CHAT + "then", turn(coming.then()))));
            }
            case DriveCues.Cue.Arriving arriving -> List.of(lang.message(CHAT + "arriving", prefix, stop,
                    Placeholder.component("side", side(arriving.bearing(), arriving.distance()))));
        };
    }

    private List<Component> steps(RoadRoute route, TagResolver prefix, TagResolver stop) {
        List<Component> lines = new ArrayList<>();
        lines.add(lang.message(CHAT + "route", prefix, stop, distance("distance", route.length())));
        List<Turn> turns = route.turns();
        double from = 0;
        for (int i = 0; i < Math.min(MOST_STEPS, turns.size()); i++) {
            Turn turn = turns.get(i);
            lines.add(lang.message(CHAT + "step", Placeholder.unparsed("step", String.valueOf(i + 1)), turn(turn),
                    distance("distance", turn.at() - from)));
            from = turn.until();
        }
        if (turns.size() > MOST_STEPS) {
            lines.add(lang.message(CHAT + "more", Placeholder.unparsed("count", String.valueOf(turns.size() - MOST_STEPS))));
        }
        return lines;
    }

    private Component line(DriveReadout readout) {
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

    private TagResolver turn(Turn turn) {
        return Placeholder.component("turn", lang.message(KEYS + "turn." + turn.kind().key(),
                Placeholder.unparsed("exit", String.valueOf(turn.exit()))));
    }

    private Component side(Bearing bearing, double distance) {
        return lang.message(KEYS + "side." + bearing.name().toLowerCase(Locale.ROOT), distance("distance", distance));
    }

    private static TagResolver distance(String name, double blocks) {
        return Placeholder.unparsed(name, Distances.text(blocks));
    }
}
