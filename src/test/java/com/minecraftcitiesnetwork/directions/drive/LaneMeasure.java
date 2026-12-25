package com.minecraftcitiesnetwork.directions.drive;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the two-way roads with a divider down them, a kerb or a strip of slabs, often with posts, and where each way's
 * lane runs: the middle of its own carriageway. Only the blocks show it; the road map has the width of the whole road.
 * Run it with {@code ./gradlew measureLanes}.
 */
final class LaneMeasure {
    private static final Logger LOGGER = Logger.getLogger(LaneMeasure.class.getName());
    /** Between two looks across the road, and along it. */
    private static final double ACROSS = 0.25;
    private static final double ALONG = 1;
    /** Not looked at, at each end, where the road meets others. */
    private static final double ENDS = 6;
    /** Looked at beyond the road's mapped edge, for a kerb it is wrong about. */
    private static final double BEYOND = 2;
    /** Within this of the road's level is the road: paths and the like are a sixteenth lower. */
    private static final double LEVEL = 0.2;
    /** A divider is higher than the road by more than this, and no wider than {@link #WIDEST}. */
    private static final double RAISED = 0.3;
    private static final double WIDEST = 3;
    /**
     * A divider stands no further than this from the road's mapped middle. Further out, slabs mark lanes on a wide road,
     * and each way's lane is not between them and the kerb.
     */
    private static final double OFF_MIDDLE = 1.5;
    /** How much of the road must show a divider, so that a kerb at a crossing or a lone bollard is not one. */
    private static final double DIVIDED = 0.5;
    /** A carriageway narrower than this is not one. */
    private static final double NARROWEST = 2;

    private LaneMeasure() {
    }

    /** Each way's lane, or null where the road has no divider down most of it. */
    static Road.@Nullable Lanes measure(@NotNull Road road, @NotNull RoadBlocks blocks) {
        if (road.oneway()) {
            return null;
        }
        Line line = road.line();
        double length = line.length();
        double reach = road.width() / 2 + BEYOND;
        int cells = (int) Math.round(2 * reach / ACROSS) + 1;
        List<Double> forward = new ArrayList<>();
        List<Double> backward = new ArrayList<>();
        int looked = 0;
        for (double s = ENDS; s <= length - ENDS; s += ALONG) {
            Point p = line.at(s);
            Point heading = line.heading(s - 1, s + 1);
            double h = Math.hypot(heading.x(), heading.z());
            if (h == 0) {
                continue;
            }
            double rx = -heading.z() / h;
            double rz = heading.x() / h;
            double[] tops = new double[cells];
            for (int i = 0; i < cells; i++) {
                double o = -reach + i * ACROSS;
                tops[i] = top(blocks, p.x() + rx * o, p.z() + rz * o, p.y() + 1);
            }
            double level = level(tops, cells, road.width() / 2 / ACROSS);
            if (Double.isNaN(level)) {
                continue;
            }
            looked++;
            double[] lanes = across(tops, level, reach);
            if (lanes != null) {
                forward.add(lanes[0]);
                backward.add(lanes[1]);
            }
        }
        if (looked == 0 || forward.size() < DIVIDED * looked) {
            return null;
        }
        return new Road.Lanes(middle(forward), middle(backward));
    }

    /**
     * Each way's lane at one look across the road, or null where no divider stands near the middle with a carriageway
     * either side of it.
     */
    private static double @Nullable [] across(double @NotNull [] tops, double level, double reach) {
        int nearest = -1;
        int end = -1;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < tops.length;) {
            if (!(tops[i] > level + RAISED)) {
                i++;
                continue;
            }
            int j = i;
            while (j < tops.length && tops[j] > level + RAISED) {
                j++;
            }
            double middle = -reach + (i + j - 1) * ACROSS / 2;
            boolean between = i > 0 && isRoad(tops[i - 1], level) && j < tops.length && isRoad(tops[j], level);
            if (between && (j - i) * ACROSS <= WIDEST && Math.abs(middle) <= OFF_MIDDLE && Math.abs(middle) < best) {
                best = Math.abs(middle);
                nearest = i;
                end = j;
            }
            i = j;
        }
        if (nearest < 0) {
            return null;
        }
        int left = nearest - 1;
        while (left > 0 && isRoad(tops[left - 1], level)) {
            left--;
        }
        int right = end;
        while (right < tops.length - 1 && isRoad(tops[right + 1], level)) {
            right++;
        }
        // Edges of the cells: each look stands for the quarter block about it.
        double rightNear = -reach + end * ACROSS - ACROSS / 2;
        double rightFar = -reach + right * ACROSS + ACROSS / 2;
        double leftNear = -reach + nearest * ACROSS - ACROSS / 2;
        double leftFar = -reach + left * ACROSS - ACROSS / 2;
        // A carriageway that runs on past the look has no edge in sight: its lane could be anywhere.
        boolean edged = left > 0 && right < tops.length - 1;
        if (!edged || rightFar - rightNear < NARROWEST || leftNear - leftFar < NARROWEST) {
            return null;
        }
        return new double[] {(rightNear + rightFar) / 2, -(leftNear + leftFar) / 2};
    }

    private static boolean isRoad(double top, double level) {
        return Math.abs(top - level) <= LEVEL;
    }

    /** How high the road is: the lowest top within its width, leaving out holes and drops well below the rest. */
    private static double level(double @NotNull [] tops, int cells, double halfCells) {
        List<Double> within = new ArrayList<>();
        int middle = cells / 2;
        for (int i = Math.max(0, (int) (middle - halfCells)); i <= Math.min(cells - 1, (int) (middle + halfCells)); i++) {
            if (!Double.isNaN(tops[i])) {
                within.add(tops[i]);
            }
        }
        if (within.isEmpty()) {
            return Double.NaN;
        }
        Collections.sort(within);
        double usual = within.get(within.size() / 2);
        return within.stream().filter(t -> t >= usual - 1).findFirst().orElse(usual);
    }

    /** The top of what stands at a column, from a block above the road down to a few below it. */
    private static double top(@NotNull RoadBlocks blocks, double x, double z, double road) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int floor = (int) Math.floor(road);
        for (int y = floor + 1; y >= floor - 3; y--) {
            double height = blocks.height(bx, y, bz);
            if (Double.isNaN(height)) {
                return Double.NaN;
            }
            if (height > 0) {
                return y + height;
            }
        }
        return Double.NaN;
    }

    private static double middle(@NotNull List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        return sorted.get(sorted.size() / 2);
    }

    /** Writes the lanes of every road with a divider, by id, for {@code plugin_roads.py}. */
    public static void main(String[] args) throws IOException, RoadNetworkReader.RoadFileException {
        RoadNetwork network;
        try (Reader in = Files.newBufferedReader(Path.of(args[0]))) {
            network = RoadNetworkReader.read(in);
        }
        double low = network.roads().stream().flatMap(r -> r.line().points().stream()).mapToDouble(Point::y).min().orElse(0);
        double high = network.roads().stream().flatMap(r -> r.line().points().stream()).mapToDouble(Point::y).max().orElse(0);
        WorldSave save = new WorldSave(Path.of(args[1]), (int) low - 8, (int) high + 8);
        Map<Integer, Road.Lanes> found = new TreeMap<>();
        for (Road road : network.roads()) {
            Road.Lanes lanes = road.closed() ? null : measure(road, save);
            if (lanes != null) {
                found.put(road.id(), lanes);
            }
        }
        List<String> lines = new ArrayList<>();
        found.forEach((id, lanes) -> lines.add(String.format(Locale.ROOT, "  \"%d\": [%.2f, %.2f]", id,
                lanes.forward(), lanes.backward())));
        Files.writeString(Path.of(args[2]), "{\n" + String.join(",\n", lines) + "\n}\n");
        LOGGER.info(found.size() + " roads have a divider; their lanes are in " + args[2]);
        if (!save.problems().isEmpty()) {
            LOGGER.warning(save.problems().size() + " chunks could not be read, so roads through them were not measured.");
        }
    }
}
