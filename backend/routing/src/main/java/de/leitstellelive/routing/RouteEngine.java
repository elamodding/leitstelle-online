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
import com.graphhopper.json.Statement;
import com.graphhopper.util.AngleCalc;
import com.graphhopper.util.CustomModel;
import com.graphhopper.util.DistanceCalcEarth;
import com.graphhopper.util.JsonFeature;
import com.graphhopper.util.JsonFeatureCollection;
import com.graphhopper.util.Parameters;
import com.graphhopper.util.PointList;
import com.graphhopper.util.details.PathDetail;
import com.graphhopper.util.shapes.GHPoint;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Berechnet Routen, Fahrzeiten und Straßen-Snaps. */
@Service
class RouteEngine {

    /** Punkt als [lon, lat], also in GeoJSON-Reihenfolge. */
    /**
     * @param junctions Stützpunkte, an denen die Route eine Straße kreuzt oder abbiegt, aufsteigend
     */
    record Route(double distance, long timeMs, double[][] points, long[] times, int[] junctions) {
    }

    record TravelTime(double distance, long timeMs) {
    }

    record SnappedPoint(double lat, double lon, String street, double distance) {
    }

    /** Halbe Kantenlänge des gesperrten Bereichs. */
    private static final double CLOSED_METERS = 15;
    /** So weit sucht eine Umleitung höchstens. */
    private static final int MAX_VISITED = 1_000_000;
    /** Dichter beieinander ist es dieselbe Kreuzung, etwa bei getrennten Fahrbahnen. */
    private static final double JUNCTION_GAP = 60;
    /** Ab diesem Winkel gilt es als Abbiegen. */
    private static final double TURN_DEGREES = 35;

    /** Ohne Abkürzungen braucht jede Suche viel Speicher und einen ganzen Kern. */
    private static final Semaphore DETOURS = new Semaphore(2);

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
        return route(from, to, List.of());
    }

    /** @param closed gesperrte Stellen, um die die Route herumführt */
    Optional<Route> route(GHPoint from, GHPoint to, List<GHPoint> closed) {
        ResponsePath path = calculate(from, to, true, closed);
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
        return Optional.of(new Route(path.getDistance(), times[n - 1], points, times,
                junctions(raw, path.getPathDetails().get(Parameters.Details.INTERSECTION))));
    }

    /** Fahrzeiten von vielen Startpunkten zu einem Ziel. Ohne Route steht an der Stelle null. */
    List<TravelTime> matrix(List<GHPoint> from, GHPoint to) {
        TravelTime[] result = new TravelTime[from.size()];
        IntStream.range(0, result.length).parallel().forEach(i -> {
            ResponsePath path = calculate(from.get(i), to, false, List.of());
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

    private static boolean acquire() {
        try {
            return DETOURS.tryAcquire(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private ResponsePath calculate(GHPoint from, GHPoint to, boolean withPoints, List<GHPoint> closed) {
        GHRequest request = new GHRequest(from, to).setProfile(GraphFactory.PROFILE);
        request.putHint(Parameters.Routing.INSTRUCTIONS, false);
        request.putHint(Parameters.Routing.CALC_POINTS, withPoints);
        if (withPoints) {
            request.setPathDetails(List.of(Parameters.Details.TIME, Parameters.Details.INTERSECTION));
        }
        GHResponse response;
        if (closed.isEmpty()) {
            response = hopper.route(request);
        } else {
            avoid(request, closed);
            if (!acquire()) {
                // Das Spiel nimmt dann die normale Strecke und lässt an der Sperrung kurz warten.
                return null;
            }
            try {
                response = hopper.route(request);
            } finally {
                DETOURS.release();
            }
        }
        return response.hasErrors() ? null : response.getBest();
    }

    /** Straßenstücke an den gesperrten Stellen fallen weg. Das geht nur ohne die vorberechneten Abkürzungen. */
    private static void avoid(GHRequest request, List<GHPoint> closed) {
        CustomModel model = new CustomModel();
        JsonFeatureCollection areas = new JsonFeatureCollection();
        GeometryFactory geometry = new GeometryFactory();
        for (int i = 0; i < closed.size(); i++) {
            GHPoint p = closed.get(i);
            double lat = CLOSED_METERS / 111_320;
            double lon = lat / Math.cos(Math.toRadians(p.lat));
            Coordinate[] box = {new Coordinate(p.lon - lon, p.lat - lat), new Coordinate(p.lon + lon, p.lat - lat),
                    new Coordinate(p.lon + lon, p.lat + lat), new Coordinate(p.lon - lon, p.lat + lat), new Coordinate(p.lon - lon, p.lat - lat)};
            areas.getFeatures().add(new JsonFeature("closed" + i, "Feature", null, geometry.createPolygon(box), Map.of()));
            model.addToPriority(Statement.If("in_closed" + i, Statement.Op.MULTIPLY, "0"));
        }
        request.setCustomModel(model.setAreas(areas));
        request.putHint(Parameters.CH.DISABLE, true);
        request.putHint(Parameters.Routing.MAX_VISITED_NODES, MAX_VISITED);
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

    /**
     * Kreuzungen, vor denen ein Fahrzeug abbremst: Straßen mit mindestens vier Armen und jedes Abbiegen. Einmündungen
     * auf gerader Strecke und Autobahnauffahrten zählen nicht.
     */
    private static int[] junctions(PointList points, List<PathDetail> details) {
        IntStream.Builder result = IntStream.builder();
        double sinceLast = JUNCTION_GAP;
        int previous = 0;
        for (PathDetail detail : details == null ? List.<PathDetail>of() : details) {
            int at = detail.getFirst();
            for (int i = previous; i < at; i++) {
                sinceLast += segment(points, i);
            }
            previous = at;
            if (at == 0 || at >= points.size() - 1 || sinceLast < JUNCTION_GAP) {
                continue;
            }
            int arms = arms(detail.getValue());
            if (arms >= 4 || arms == 3 && turn(points, at) > TURN_DEGREES) {
                result.add(at);
                sinceLast = 0;
            }
        }
        return result.build().toArray();
    }

    /** Befahrbare Straßen an einer Kreuzung, auch die, aus der die Route kommt. */
    private static int arms(Object intersection) {
        if (!(intersection instanceof Map<?, ?> values) || !(values.get("entries") instanceof List<?> entries)) {
            return 0;
        }
        int arms = (int) entries.stream().filter(Boolean.TRUE::equals).count();
        // Aus einer Einbahnstraße kommend darf die Route nicht zurück, der Arm zählt trotzdem.
        return values.get("in") instanceof Integer in && !Boolean.TRUE.equals(entries.get(in)) ? arms + 1 : arms;
    }

    private static double turn(PointList p, int i) {
        double before = AngleCalc.ANGLE_CALC.calcAzimuth(p.getLat(i - 1), p.getLon(i - 1), p.getLat(i), p.getLon(i));
        double after = AngleCalc.ANGLE_CALC.calcAzimuth(p.getLat(i), p.getLon(i), p.getLat(i + 1), p.getLon(i + 1));
        double difference = Math.abs(after - before) % 360;
        return Math.min(difference, 360 - difference);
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
