package de.leitstellelive.routing;

import java.util.function.Consumer;
import de.leitstellelive.routing.ImportProgress.Phase;
import com.carrotsearch.hppc.LongIntHashMap;
import com.carrotsearch.hppc.LongObjectHashMap;
import com.graphhopper.reader.ReaderElement;
import com.graphhopper.reader.ReaderNode;
import com.graphhopper.reader.ReaderRelation;
import com.graphhopper.reader.ReaderWay;
import com.graphhopper.reader.osm.OSMInputFile;
import com.graphhopper.reader.osm.SkipOptions;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sucht Ufer, Berge und Küste für die Einsätze der Wasser-, Berg- und Seenotrettung, Krankenhäuser, an denen ein
 * Notarzt zusteigen kann, und die Orte aus {@link PoiKinds}. In der OSM-Datei stehen Punkte
 * vor Wegen und Wege vor Relationen, deshalb merkt sich ein Vorlauf, welche Punkte gebraucht werden.
 *
 * <p>Zeilenformat: {@code T  Art  Name  (leer)  (leer)  lat  lon} mit den Arten WATER, MOUNTAIN, COAST und HOSPITAL und
 * {@code O  Art  Name  (leer)  (leer)  lat  lon} für die übrigen Orte.
 */
final class TerrainScan {

    private record Mark(String kind, String name) {
    }

    private static final Set<String> PEAKS = Set.of("peak", "saddle", "ridge", "rock");
    /** Hügel im Flachland sind kein Einsatzgebiet der Bergrettung. */
    private static final double MIN_ELEVATION = 400;
    /** Von langen Ufern reicht jeder achte Punkt. */
    private static final int STEP = 8;
    /** Höchstens so viele Punkte je Art und Rasterzelle (ca. 1 km²). */
    private static final int MAX_PER_CELL = 2;
    /** Von Waldrändern und Feldern reicht ein Punkt alle paar hundert Meter. */
    private static final int AREA_STEP = 60;

    private final LongObjectHashMap<Mark> marks = new LongObjectHashMap<>();
    private final LongObjectHashMap<Mark> places = new LongObjectHashMap<>();
    /** Millionen Orte haben keinen Namen, sie teilen sich je Art eine Markierung. */
    private final Map<String, Mark> unnamed = new HashMap<>();
    private final Map<String, Integer> kinds = new HashMap<>();
    private final LongIntHashMap perCell = new LongIntHashMap();
    private long written;
    private long pois;

    private TerrainScan() {
    }

    /** @param ways bekommt nebenbei jeden Weg, damit die große Datei nicht noch einmal gelesen werden muss */
    static TerrainScan of(Path osmFile, Consumer<Phase> progress, Consumer<ReaderWay> ways, BoundaryScan boundaries) throws Exception {
        TerrainScan scan = new TerrainScan();
        // Große Seen sind Relationen, deren Uferlinien selbst keine Angaben tragen.
        LongObjectHashMap<String> shores = new LongObjectHashMap<>();
        // Dasselbe gilt für Wälder, Schulgelände und Gebäude mit Innenhof.
        LongObjectHashMap<Mark> outlines = new LongObjectHashMap<>();
        read(osmFile, new SkipOptions(true, true, false), element -> {
            if (element instanceof ReaderRelation relation) {
                boundaries.note(relation);
            }
            if (element instanceof ReaderRelation relation && isLake(relation)) {
                relation.getMembers().forEach(m -> {
                    if (m.getType() == ReaderElement.Type.WAY && !"inner".equals(m.getRole())) {
                        shores.put(m.getRef(), name(relation));
                    }
                });
            }
            if (element instanceof ReaderRelation relation && "multipolygon".equals(relation.getTag("type", ""))) {
                Mark mark = scan.poi(relation);
                if (mark != null) {
                    List<ReaderRelation.Member> outer = relation.getMembers().stream()
                            .filter(m -> m.getType() == ReaderElement.Type.WAY && !"inner".equals(m.getRole())).toList();
                    outer.stream().limit(PoiKinds.isArea(mark.kind) ? outer.size() : 1).forEach(m -> outlines.put(m.getRef(), mark));
                }
            }
        });
        progress.accept(Phase.TERRAIN);
        read(osmFile, new SkipOptions(true, false, true), element -> {
            if (element instanceof ReaderWay way) {
                ways.accept(way);
                boundaries.note(way);
                Mark mark = classify(way);
                if (mark == null && shores.containsKey(way.getId())) {
                    mark = new Mark("WATER", shores.get(way.getId()));
                }
                if (mark != null) {
                    // Von einem Krankenhaus genügt ein Punkt.
                    int end = mark.kind.equals("HOSPITAL") ? 1 : way.getNodes().size();
                    for (int i = 0; i < end; i += STEP) {
                        scan.marks.put(way.getNodes().get(i), mark);
                    }
                }
                Mark place = scan.poi(way);
                boolean own = place != null;
                if (!own) {
                    place = outlines.get(way.getId());
                }
                if (place != null && !(own && isSpare(place.kind, way.getId()))) {
                    scan.note(way, place);
                }
            }
        });
        return scan;
    }

    /** Felder, Wälder und Parkplätze gibt es im Überfluss, ein Teil davon genügt und spart Arbeitsspeicher. */
    private static boolean isSpare(String kind, long way) {
        return switch (kind) {
            case "FIELD" -> way % 6 != 0;
            case "FOREST" -> way % 3 != 0;
            case "PARKING" -> way % 2 != 0;
            default -> false;
        };
    }

    private Mark poi(ReaderElement e) {
        PoiKinds.Poi poi = PoiKinds.of(e);
        return poi == null ? null : poi.name().isEmpty() ? unnamed.computeIfAbsent(poi.kind(), k -> new Mark(k, "")) : new Mark(poi.kind(), poi.name());
    }

    /** Ein Punkt je Einrichtung, bei Strecken und großen Flächen mehrere. Punkte, die schon für etwas stehen, bleiben dabei. */
    private void note(ReaderWay way, Mark mark) {
        int step = PoiKinds.isLine(mark.kind) ? STEP : PoiKinds.isArea(mark.kind) ? AREA_STEP : 0;
        boolean found = false;
        for (int i = 0; i < way.getNodes().size(); i += Math.max(1, step)) {
            long node = way.getNodes().get(i);
            if (!places.containsKey(node)) {
                places.put(node, mark);
                found = true;
                if (step == 0) {
                    return;
                }
            }
        }
        // Eine kleine Fläche, deren erster Punkt schon zum Nachbarn gehört, nimmt den nächsten freien.
        for (int i = 1; !found && step > 1 && i < way.getNodes().size(); i++) {
            long node = way.getNodes().get(i);
            if (!places.containsKey(node)) {
                places.put(node, mark);
                found = true;
            }
        }
    }

    private interface Visitor {
        void visit(ReaderElement element);
    }

    private static void read(Path osmFile, SkipOptions skip, Visitor visitor) throws Exception {
        try (OSMInputFile in = new OSMInputFile(osmFile.toFile()).setWorkerThreads(2).setSkipOptions(skip).open()) {
            ReaderElement element;
            while ((element = in.getNext()) != null) {
                visitor.visit(element);
            }
        }
    }

    /** Teiche, Becken und namenlose Tümpel zählen nicht. */
    private static boolean isLake(ReaderElement e) {
        return "water".equals(e.getTag("natural")) && !name(e).isEmpty()
                && !Set.of("pond", "basin", "wastewater", "fountain", "reflecting_pool", "stream", "moat")
                .contains(e.getTag("water", ""));
    }

    private static boolean isHospital(ReaderElement e) {
        return "hospital".equals(e.getTag("amenity")) && !name(e).isEmpty() && !"no".equals(e.getTag("emergency"));
    }

    private static Mark classify(ReaderWay way) {
        if (isHospital(way)) {
            return new Mark("HOSPITAL", name(way));
        }
        String natural = way.getTag("natural", "");
        String waterway = way.getTag("waterway", "");
        if (natural.equals("coastline")) {
            return new Mark("COAST", "");
        }
        if (isLake(way) || (waterway.equals("river") || waterway.equals("canal")) && !name(way).isEmpty()) {
            return new Mark("WATER", name(way));
        }
        return natural.equals("cliff") && !name(way).isEmpty() ? new Mark("MOUNTAIN", name(way)) : null;
    }

    private static Mark classify(ReaderNode node) {
        if (node.hasTags() && isHospital(node)) {
            return new Mark("HOSPITAL", name(node));
        }
        if (!node.hasTags() || !PEAKS.contains(node.getTag("natural", "")) || name(node).isEmpty()) {
            return null;
        }
        String elevation = node.getTag("ele", "").replace(',', '.').replaceAll("[^0-9.].*", "");
        return elevation.matches("\\d+(\\.\\d*)?") && Double.parseDouble(elevation) >= MIN_ELEVATION
                ? new Mark("MOUNTAIN", name(node)) : null;
    }

    private static String name(ReaderElement e) {
        return e.getTag("name", "").trim();
    }

    /** Schreibt den Punkt, falls er zu einem gesuchten Gelände oder Ort gehört. */
    void write(ReaderNode node, BufferedWriter out) throws IOException {
        Mark mark = marks.get(node.getId());
        if (mark == null) {
            mark = classify(node);
        }
        if (mark != null && fits(mark.kind, node, MAX_PER_CELL)) {
            GeodataExtractor.write(out, "T", mark.kind, mark.name, "", "", node.getLat(), node.getLon());
            written++;
        }
        place(places.get(node.getId()), node, out);
        if (node.hasTags()) {
            place(poi(node), node, out);
        }
    }

    private void place(Mark mark, ReaderNode node, BufferedWriter out) throws IOException {
        if (mark != null && (mark.kind.equals(PoiKinds.SIGNAL) || fits(mark.kind, node, PoiKinds.isCommon(mark.kind) ? 1 : MAX_PER_CELL))) {
            GeodataExtractor.write(out, "O", mark.kind, mark.name, "", "", node.getLat(), node.getLon());
            pois++;
        }
    }

    private boolean fits(String kind, ReaderNode node, int max) {
        long cell = (Math.round(node.getLat() * 100) + 9_000) * 100_000L + Math.round(node.getLon() * 66) + 12_000;
        return perCell.addTo(cell * 1000 + kinds.computeIfAbsent(kind, k -> kinds.size()), 1) <= max;
    }

    long written() {
        return written;
    }

    long pois() {
        return pois;
    }
}
