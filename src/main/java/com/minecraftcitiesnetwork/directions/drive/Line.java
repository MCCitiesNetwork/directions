package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A line through points, measured horizontally from its start. */
public final class Line {
    /** The nearest point of a line: how far along it is, and how far away. */
    public record Near(double along, double distance, @NotNull Point point) {
    }

    private final List<Point> points;
    private final double[] alongs;

    /** @param points at least one */
    public Line(@NotNull List<Point> points) {
        if (points.isEmpty()) {
            throw new IllegalArgumentException("a line needs a point");
        }
        this.points = List.copyOf(points);
        this.alongs = new double[points.size()];
        for (int i = 1; i < alongs.length; i++) {
            Point previous = this.points.get(i - 1);
            alongs[i] = alongs[i - 1] + this.points.get(i).distanceTo(previous.x(), previous.z());
        }
    }

    public static @NotNull Line join(@NotNull List<Line> lines) {
        List<Point> joined = new ArrayList<>();
        for (Line line : lines) {
            for (Point point : line.points) {
                if (joined.isEmpty() || !joined.getLast().equals(point)) {
                    joined.add(point);
                }
            }
        }
        return new Line(joined);
    }

    public @NotNull List<Point> points() {
        return points;
    }

    public double length() {
        return alongs[alongs.length - 1];
    }

    /** How far along its point number {@code i} is. */
    double alongOf(int i) {
        return alongs[i];
    }

    /** The last of its points that is no further than that along. */
    int pointAt(double along) {
        int found = Arrays.binarySearch(alongs, along);
        return Math.max(0, found >= 0 ? found : -found - 2);
    }

    /** The point that far along, or the end it is past. */
    public @NotNull Point at(double along) {
        if (along <= 0) {
            return points.getFirst();
        }
        if (along >= length()) {
            return points.getLast();
        }
        int found = Arrays.binarySearch(alongs, along);
        if (found >= 0) {
            return points.get(found);
        }
        int i = -found - 1;
        return between(i, (along - alongs[i - 1]) / (alongs[i] - alongs[i - 1]));
    }

    /** The direction from one place on the line to another. */
    public @NotNull Point heading(double from, double to) {
        Point a = at(from);
        Point b = at(to);
        return new Point(b.x() - a.x(), 0, b.z() - a.z());
    }

    /** The nearest point between two places on the line. */
    public @NotNull Near nearest(double x, double z, double from, double to) {
        double low = Math.clamp(from, 0, length());
        double high = Math.clamp(to, low, length());
        Point start = at(low);
        Near best = new Near(low, start.distanceTo(x, z), start);
        int first = Arrays.binarySearch(alongs, low);
        for (int i = Math.max(1, first < 0 ? -first - 1 : first); i < alongs.length && alongs[i - 1] <= high; i++) {
            double piece = alongs[i] - alongs[i - 1];
            if (piece == 0) {
                continue;
            }
            Point a = points.get(i - 1);
            Point b = points.get(i);
            double t = ((x - a.x()) * (b.x() - a.x()) + (z - a.z()) * (b.z() - a.z())) / (piece * piece);
            double along = Math.clamp(alongs[i - 1] + t * piece, Math.max(low, alongs[i - 1]), Math.min(high, alongs[i]));
            Point point = between(i, (along - alongs[i - 1]) / piece);
            double distance = point.distanceTo(x, z);
            if (distance < best.distance()) {
                best = new Near(along, distance, point);
            }
        }
        return best;
    }

    public @NotNull Line part(double from, double to) {
        List<Point> part = new ArrayList<>();
        part.add(at(from));
        for (int i = 0; i < alongs.length; i++) {
            if (alongs[i] > from && alongs[i] < to) {
                part.add(points.get(i));
            }
        }
        part.add(at(to));
        return new Line(part);
    }

    public @NotNull Line reversed() {
        return new Line(points.reversed());
    }

    private @NotNull Point between(int i, double t) {
        Point a = points.get(i - 1);
        Point b = points.get(i);
        return new Point(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t);
    }
}
