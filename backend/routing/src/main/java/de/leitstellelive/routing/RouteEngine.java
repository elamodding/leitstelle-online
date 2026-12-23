package de.leitstellelive.routing;

import com.graphhopper.GHRequest;
import com.graphhopper.GHResponse;
import com.graphhopper.GraphHopper;
import com.graphhopper.ResponsePath;
import com.graphhopper.routing.ev.EnumEncodedValue;
import com.graphhopper.routing.ev.RoadClass;
import com.graphhopper.routing.ev.VehicleAccess;
import com.graphhopper.routing.util.EdgeFilter;
import com.graphhopper.storage.index.Snap;
import com.graphhopper.util.DistanceCalcEarth;
import com.graphhopper.util.Parameters;
import com.graphhopper.util.PointList;
import com.graphhopper.util.details.PathDetail;
import com.graphhopper.util.shapes.GHPoint;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Berechnet Routen, Fahrzeiten und Straßen-Snaps. */
@Service
class RouteEngine {

    /** Punkt als [lon, lat], also in GeoJSON-Reihenfolge. */
    record Route(double distance, long timeMs, double[][] points, long[] times) {
    }

    record TravelTime(double distance, long timeMs) {
    }

    record SnappedPoint(double lat, double lon, String street, double distance) {
    }

    private final GraphHopper hopper;
    private final EdgeFilter roadFilter;

    @Autowired
    RouteEngine(@Value("${routing.graph-dir}") String graphDir) {
        this(GraphFactory.load(Path.of(graphDir)));
    }

    RouteEngine(GraphHopper hopper) {
        this.hopper = hopper;
        var encoding = hopper.getEncodingManager();
        var access = encoding.getBooleanEncodedValue(VehicleAccess.key("car"));
        EnumEncodedValue<RoadClass> roadClass = encoding.getEnumEncodedValue(RoadClass.KEY, RoadClass.class);
        this.roadFilter = edge -> (edge.get(access) || edge.getReverse(access))
                && edge.get(roadClass) != RoadClass.TRACK;
    }

    Optional<Route> route(GHPoint from, GHPoint to) {
        ResponsePath path = calculate(from, to, true);
        if (path == null) {
            return Optional.empty();
        }
        PointList raw = path.getPoints();
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        // Start und Ziel auf demselben Straßenpunkt: Route aus zwei gleichen Punkten.
        int n = Math.max(2, raw.size());
        double[][] points = new double[n][];
        for (int i = 0; i < n; i++) {
            int k = Math.min(i, raw.size() - 1);
            points[i] = new double[] {round(raw.getLon(k)), round(raw.getLat(k))};
        }
        long[] times = cumulativeTimes(raw, path.getPathDetails().get(Parameters.Details.TIME), n);
        return Optional.of(new Route(path.getDistance(), times[n - 1], points, times));
    }

    /** Fahrzeiten von vielen Startpunkten zu einem Ziel. Ohne Route steht an der Stelle null. */
    List<TravelTime> matrix(List<GHPoint> from, GHPoint to) {
        TravelTime[] result = new TravelTime[from.size()];
        IntStream.range(0, result.length).parallel().forEach(i -> {
            ResponsePath path = calculate(from.get(i), to, false);
            result[i] = path == null ? null : new TravelTime(path.getDistance(), path.getTime());
        });
        return java.util.Arrays.asList(result);
    }

    /** Nächster befahrbarer Straßenpunkt samt Straßenname. */
    Optional<SnappedPoint> snap(GHPoint point) {
        Snap snap = hopper.getLocationIndex().findClosest(point.lat, point.lon, roadFilter);
        if (!snap.isValid()) {
            return Optional.empty();
        }
        GHPoint p = snap.getSnappedPoint();
        return Optional.of(new SnappedPoint(round(p.lat), round(p.lon), snap.getClosestEdge().getName(),
                snap.getQueryDistance()));
    }

    /** Bereiche, die von mindestens einem Standort in der Zeit erreichbar sind. */
    CoverageMap.Result coverage(List<CoverageMap.Source> sources, int seconds) {
        return new CoverageMap(hopper, roadFilter).calculate(sources, seconds);
    }

    String dataDate() {
        return hopper.getProperties().get("datareader.data.date");
    }

    private ResponsePath calculate(GHPoint from, GHPoint to, boolean withPoints) {
        GHRequest request = new GHRequest(from, to).setProfile(GraphFactory.PROFILE);
        request.putHint(Parameters.Routing.INSTRUCTIONS, false);
        request.putHint(Parameters.Routing.CALC_POINTS, withPoints);
        if (withPoints) {
            request.setPathDetails(List.of(Parameters.Details.TIME));
        }
        GHResponse response = hopper.route(request);
        return response.hasErrors() ? null : response.getBest();
    }

    /**
     * GraphHopper liefert die Fahrzeit je Straßenabschnitt. Innerhalb eines Abschnitts wird sie nach
     * Strecke auf die Stützpunkte verteilt, sodass jeder Punkt der Polyline einen Zeitstempel hat.
     */
    private static long[] cumulativeTimes(PointList points, List<PathDetail> details, int size) {
        long[] times = new long[size];
        double elapsed = 0;
        if (details != null) {
            for (PathDetail detail : details) {
                double millis = detail.getValue() == null ? 0 : ((Number) detail.getValue()).doubleValue();
                double total = 0;
                for (int i = detail.getFirst(); i < detail.getLast(); i++) {
                    total += segment(points, i);
                }
                double covered = 0;
                for (int i = detail.getFirst(); i < detail.getLast(); i++) {
                    covered += segment(points, i);
                    times[i + 1] = Math.round(elapsed + (total == 0 ? millis : millis * covered / total));
                }
                elapsed += millis;
            }
        }
        for (int i = 1; i < size; i++) {
            times[i] = Math.max(times[i], times[i - 1]);
        }
        return times;
    }

    private static double segment(PointList p, int i) {
        return DistanceCalcEarth.DIST_EARTH.calcDist(p.getLat(i), p.getLon(i), p.getLat(i + 1), p.getLon(i + 1));
    }

    private static double round(double value) {
        return Math.round(value * 1e6) / 1e6;
    }

    @PreDestroy
    void close() {
        hopper.close();
    }
}
