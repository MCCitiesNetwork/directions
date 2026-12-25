package com.minecraftcitiesnetwork.directions.drive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds small road networks for tests. Roads are straight and 10 wide unless they say otherwise. */
public final class Roads {
    private final Map<Integer, Point> nodes = new HashMap<>();
    private final List<Road> roads = new ArrayList<>();

    public Roads node(int id, double x, double z) { return node(id, x, 64, z); }

    public Roads node(int id, double x, double y, double z) {
        nodes.put(id, new Point(x, y, z));
        return this;
    }

    public Roads road(int from, int to, String... flags) { return via(from, to, List.of(), flags); }

    /** Flags: oneway, highway, roundabout, guessed, closed. The road's id is its place in the order added, from 0. */
    public Roads via(int from, int to, List<Point> between, String... flags) {
        List<Point> points = new ArrayList<>();
        points.add(nodes.get(from));
        points.addAll(between);
        points.add(nodes.get(to));
        Set<String> f = Set.of(flags);
        roads.add(new Road(roads.size(), from, to, f.contains("oneway"), 10, f.contains("highway"),
                f.contains("roundabout"), f.contains("guessed"), f.contains("closed"), null, new Line(points)));
        return this;
    }

    public RoadNetwork build() { return new RoadNetwork(roads); }
}
