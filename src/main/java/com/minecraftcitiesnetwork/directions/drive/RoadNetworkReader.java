package com.minecraftcitiesnetwork.directions.drive;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads a road file. Any mistake rejects the whole file: half a network would send players the wrong way. */
public final class RoadNetworkReader {
    private static final int VERSION = 1;
    /** Used where the width could not be measured. */
    private static final double USUAL_WIDTH = 6;

    /** Why a file was rejected. */
    public static final class RoadFileException extends Exception {
        RoadFileException(@NotNull String message) {
            super(message);
        }
    }

    private RoadNetworkReader() {
    }

    public static @NotNull RoadNetwork read(@NotNull Reader json) throws RoadFileException {
        JsonElement root;
        try {
            root = JsonParser.parseReader(json);
        } catch (JsonParseException e) {
            throw new RoadFileException("not valid JSON");
        }
        if (!root.isJsonObject()) {
            throw new RoadFileException("not valid JSON");
        }
        JsonObject file = root.getAsJsonObject();
        int version = whole(file, "version", "file");
        if (version != VERSION) {
            throw new RoadFileException("unknown version " + version);
        }
        Set<Integer> nodes = new HashSet<>();
        for (JsonElement node : list(file, "nodes", "file")) {
            if (!node.isJsonArray() || node.getAsJsonArray().size() != 4) {
                throw new RoadFileException("bad node " + node);
            }
            for (JsonElement value : node.getAsJsonArray()) {
                if (!isFinite(value)) {
                    throw new RoadFileException("bad node " + node);
                }
            }
            nodes.add(node.getAsJsonArray().get(0).getAsInt());
        }
        List<Road> roads = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        for (JsonElement road : list(file, "roads", "file")) {
            if (!road.isJsonObject()) {
                throw new RoadFileException("bad road " + road);
            }
            Road read = road(road.getAsJsonObject(), nodes);
            if (!ids.add(read.id())) {
                throw new RoadFileException("road " + read.id() + ": id used twice");
            }
            roads.add(read);
        }
        if (roads.isEmpty()) {
            throw new RoadFileException("no roads");
        }
        return new RoadNetwork(roads);
    }

    private static @NotNull Road road(@NotNull JsonObject road, @NotNull Set<Integer> nodes) throws RoadFileException {
        int id = whole(road, "id", "road");
        String where = "road " + id;
        int from = whole(road, "from", where);
        int to = whole(road, "to", where);
        for (int node : new int[]{from, to}) {
            if (!nodes.contains(node)) {
                throw new RoadFileException(where + ": no node " + node);
            }
        }
        double width = number(road, "width", where);
        JsonElement kind = road.get("kind");
        String name = kind != null && kind.isJsonPrimitive() ? kind.getAsString() : "none";
        if (!name.equals("road") && !name.equals("highway")) {
            throw new RoadFileException(where + ": unknown kind " + name);
        }
        List<Point> points = new ArrayList<>();
        for (JsonElement point : list(road, "points", where)) {
            points.add(point(point, where));
        }
        if (points.size() < 2) {
            throw new RoadFileException(where + ": fewer than two points");
        }
        return new Road(id, from, to, flag(road, "oneway", where), width > 0 ? width : USUAL_WIDTH,
                name.equals("highway"), flag(road, "roundabout", where), flag(road, "guessed", where),
                road.has("closed") && flag(road, "closed", where), lanes(road, where), new Line(points));
    }

    private static Road.@Nullable Lanes lanes(@NotNull JsonObject road, @NotNull String where)
            throws RoadFileException {
        JsonElement lanes = road.get("lanes");
        if (lanes == null) {
            return null;
        }
        if (lanes instanceof JsonArray pair && pair.size() == 2 && isFinite(pair.get(0)) && isFinite(pair.get(1))) {
            return new Road.Lanes(pair.get(0).getAsDouble(), pair.get(1).getAsDouble());
        }
        throw new RoadFileException(where + ": bad lanes " + lanes);
    }

    private static @NotNull Point point(@NotNull JsonElement json, @NotNull String where) throws RoadFileException {
        if (json.isJsonArray() && json.getAsJsonArray().size() == 3) {
            JsonArray p = json.getAsJsonArray();
            if (isFinite(p.get(0)) && isFinite(p.get(1)) && isFinite(p.get(2))) {
                return new Point(p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble());
            }
        }
        throw new RoadFileException(where + ": bad point " + json);
    }

    private static @NotNull JsonArray list(@NotNull JsonObject in, @NotNull String key,
            @NotNull String where) throws RoadFileException {
        if (!(in.get(key) instanceof JsonArray list)) {
            throw new RoadFileException(where + ": no " + key);
        }
        return list;
    }

    private static int whole(@NotNull JsonObject in, @NotNull String key,
            @NotNull String where) throws RoadFileException {
        return (int) number(in, key, where);
    }

    private static double number(@NotNull JsonObject in, @NotNull String key,
            @NotNull String where) throws RoadFileException {
        JsonElement value = in.get(key);
        if (!isFinite(value)) {
            throw new RoadFileException(where + ": no " + key);
        }
        return value.getAsDouble();
    }

    private static boolean flag(@NotNull JsonObject in, @NotNull String key,
            @NotNull String where) throws RoadFileException {
        JsonElement value = in.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new RoadFileException(where + ": no " + key);
        }
        return value.getAsBoolean();
    }

    private static boolean isFinite(@Nullable JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                && Double.isFinite(value.getAsDouble());
    }
}
