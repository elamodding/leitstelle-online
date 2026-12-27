package de.leitstellelive.routing;

import com.carrotsearch.hppc.IntHashSet;
import com.carrotsearch.hppc.LongIntHashMap;
import com.carrotsearch.hppc.cursors.LongIntCursor;
import com.graphhopper.GraphHopper;
import com.graphhopper.routing.querygraph.QueryGraph;
import com.graphhopper.routing.util.EdgeFilter;
import com.graphhopper.routing.weighting.Weighting;
import com.graphhopper.storage.index.Snap;
import com.graphhopper.util.DistanceCalcEarth;
import com.graphhopper.util.EdgeExplorer;
import com.graphhopper.util.EdgeIterator;
import com.graphhopper.util.FetchMode;
import com.graphhopper.util.PMap;
import com.graphhopper.util.PointList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Berechnet, welche Straßen sich in einer bestimmten Zeit erreichen lassen, als Raster. Alle Standorte mit gleichem
 * Tempo und gleicher Ausrückzeit laufen in einer gemeinsamen Suche, deshalb kosten viele Wachen kaum mehr als wenige.
 */
final class CoverageMap {

    /**
     * @param factor Tempo im Vergleich zur berechneten Fahrzeit
     * @param delay  Sekunden bis zum Ausrücken
     * @param top    Höchsttempo in km/h, 0 ohne
     */
    record Source(double lat, double lon, double factor, int delay, double top) {
    }

    private record Group(double factor, int delay, double top) {
    }

    /**
     * @param zoom  die Weltkarte (Web-Mercator) ist {@code 2^zoom} Zellen breit
     * @param cells je Zelle drei Werte hintereinander: x, y und kürzeste Fahrzeit in Sekunden
     */
    record Result(int zoom, int[] cells) {
    }

    /** Reihenfolge nach Gewicht wie bei der Routenberechnung, die Zeit läuft mit. */
    private record Label(int node, double weight, double millis) {
    }

    /** Rund 190 m je Zelle in der Mitte Deutschlands. */
    private static final int FINEST_ZOOM = 17;
    /** Standorte weiter weg von jeder Straße liegen außerhalb der Karte. */
    private static final double MAX_SNAP_METERS = 2000;
    private static final int MAX_CELLS = 60_000;
    /** Abstand der Punkte entlang einer Straße, kleiner als eine Zelle. */
    private static final double STEP_METERS = 90;

    private final GraphHopper hopper;
    private final EdgeFilter roads;

    CoverageMap(GraphHopper hopper, EdgeFilter roads) {
        this.hopper = hopper;
        this.roads = roads;
    }

    Result calculate(List<Source> sources, int seconds) {
        Map<Group, List<Snap>> groups = new LinkedHashMap<>();
        for (Source source : sources) {
            if (source.delay >= seconds) {
                continue;
            }
            Snap snap = hopper.getLocationIndex().findClosest(source.lat, source.lon, roads);
            if (snap.isValid() && snap.getQueryDistance() < MAX_SNAP_METERS) {
                groups.computeIfAbsent(new Group(source.factor, source.delay, source.top), g -> new ArrayList<>()).add(snap);
            }
        }
        LongIntHashMap finest = new LongIntHashMap();
        groups.forEach((group, snaps) -> search(snaps, group, seconds, finest));
        LongIntHashMap cells = finest;
        int zoom = FINEST_ZOOM;
        while (cells.size() > MAX_CELLS) {
            cells = coarser(cells);
            zoom--;
        }
        int[] result = new int[3 * cells.size()];
        int i = 0;
        for (LongIntCursor c : cells) {
            result[i++] = (int) (c.key >> 32);
            result[i++] = (int) c.key;
            result[i++] = c.value;
        }
        return new Result(zoom, result);
    }

    private void search(List<Snap> snaps, Group group, int seconds, LongIntHashMap cells) {
        double factor = group.factor;
        QueryGraph graph = QueryGraph.create(hopper.getBaseGraph(), snaps);
        Weighting weighting = graph.wrapWeighting(
                hopper.createWeighting(hopper.getProfile(GraphFactory.PROFILE), new PMap()));
        EdgeExplorer explorer = graph.createEdgeExplorer();
        double limit = 1000 * seconds * factor;
        // Ein Meter dauert mit Höchsttempo mindestens so viele Millisekunden, umgerechnet auf die Zeiten des Graphen.
        double slowest = group.top <= 0 ? 0 : 3600 / group.top * factor;
        PriorityQueue<Label> queue = new PriorityQueue<>(Comparator.comparingDouble(Label::weight));
        snaps.forEach(s -> queue.add(new Label(s.getClosestNode(), 0, 1000.0 * group.delay * factor)));
        IntHashSet settled = new IntHashSet();
        while (!queue.isEmpty()) {
            Label label = queue.poll();
            if (!settled.add(label.node)) {
                continue;
            }
            EdgeIterator edge = explorer.setBaseNode(label.node);
            while (edge.next()) {
                double weight = weighting.calcEdgeWeight(edge, false);
                if (Double.isInfinite(weight)) {
                    continue;
                }
                double millis = Math.max(weighting.calcEdgeMillis(edge, false), edge.getDistance() * slowest);
                mark(edge.fetchWayGeometry(FetchMode.ALL), label.millis, millis, limit, factor, cells);
                if (label.millis + millis <= limit && !settled.contains(edge.getAdjNode())) {
                    queue.add(new Label(edge.getAdjNode(), label.weight + weight, label.millis + millis));
                }
            }
        }
    }

    /** Trägt den erreichbaren Teil einer Straße ein, ab ihrem Anfang gleichmäßig nach Strecke. */
    private static void mark(PointList points, double start, double millis, double limit, double factor,
                             LongIntHashMap cells) {
        double total = 0;
        for (int i = 1; i < points.size(); i++) {
            total += length(points, i);
        }
        put(points.getLat(0), points.getLon(0), start, factor, cells);
        double covered = 0;
        for (int i = 1; i < points.size(); i++) {
            double length = length(points, i);
            int steps = Math.max(1, (int) Math.ceil(length / STEP_METERS));
            for (int k = 1; k <= steps; k++) {
                double share = (double) k / steps;
                double time = start + (total == 0 ? millis : millis * (covered + length * share) / total);
                if (time > limit) {
                    return;
                }
                put(points.getLat(i - 1) + share * (points.getLat(i) - points.getLat(i - 1)),
                        points.getLon(i - 1) + share * (points.getLon(i) - points.getLon(i - 1)), time, factor, cells);
            }
            covered += length;
        }
    }

    private static double length(PointList points, int i) {
        return DistanceCalcEarth.DIST_EARTH.calcDist(points.getLat(i - 1), points.getLon(i - 1), points.getLat(i),
                points.getLon(i));
    }

    private static void put(double lat, double lon, double millis, double factor, LongIntHashMap cells) {
        int size = 1 << FINEST_ZOOM;
        int x = (int) ((lon + 180) / 360 * size);
        double sin = Math.sin(Math.toRadians(lat));
        int y = (int) ((0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI)) * size);
        minimum(cells, x, y, (int) Math.round(millis / factor / 1000));
    }

    private static LongIntHashMap coarser(LongIntHashMap cells) {
        LongIntHashMap result = new LongIntHashMap();
        for (LongIntCursor c : cells) {
            minimum(result, (int) (c.key >> 32) >> 1, (int) c.key >> 1, c.value);
        }
        return result;
    }

    private static void minimum(LongIntHashMap cells, int x, int y, int seconds) {
        long key = (long) x << 32 | y;
        int index = cells.indexOf(key);
        if (!cells.indexExists(index)) {
            cells.indexInsert(index, key, seconds);
        } else if (cells.indexGet(index) > seconds) {
            cells.indexReplace(index, seconds);
        }
    }
}
