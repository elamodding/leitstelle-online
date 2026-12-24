package de.leitstellelive.routing;

import java.util.function.Consumer;
import de.leitstellelive.routing.ImportProgress.Phase;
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
import java.util.Map;
import java.util.Set;

/**
 * Sucht Ufer, Berge und Küste für die Einsätze der Wasser-, Berg- und Seenotrettung und Krankenhäuser, an denen ein
 * Notarzt zusteigen kann. In der OSM-Datei stehen Punkte
 * vor Wegen und Wege vor Relationen, deshalb merkt sich ein Vorlauf, welche Punkte gebraucht werden.
 *
 * <p>Zeilenformat: {@code T  Art  Name  (leer)  (leer)  lat  lon} mit den Arten WATER, MOUNTAIN, COAST und HOSPITAL.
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

    private final LongObjectHashMap<Mark> marks = new LongObjectHashMap<>();
    private final Map<String, Integer> perCell = new HashMap<>();
    private long written;

    private TerrainScan() {
    }

    /** @param ways bekommt nebenbei jeden Weg, damit die große Datei nicht noch einmal gelesen werden muss */
    static TerrainScan of(Path osmFile, Consumer<Phase> progress, Consumer<ReaderWay> ways) throws Exception {
        TerrainScan scan = new TerrainScan();
        // Große Seen sind Relationen, deren Uferlinien selbst keine Angaben tragen.
        LongObjectHashMap<String> shores = new LongObjectHashMap<>();
        read(osmFile, new SkipOptions(true, true, false), element -> {
            if (element instanceof ReaderRelation relation && isLake(relation)) {
                relation.getMembers().forEach(m -> {
                    if (m.getType() == ReaderElement.Type.WAY && !"inner".equals(m.getRole())) {
                        shores.put(m.getRef(), name(relation));
                    }
                });
            }
        });
        progress.accept(Phase.TERRAIN);
        read(osmFile, new SkipOptions(true, false, true), element -> {
            if (element instanceof ReaderWay way) {
                ways.accept(way);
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
            }
        });
        return scan;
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

    /** Schreibt den Punkt, falls er zu einem gesuchten Gelände gehört. */
    void write(ReaderNode node, BufferedWriter out) throws IOException {
        Mark mark = marks.get(node.getId());
        if (mark == null) {
            mark = classify(node);
        }
        if (mark == null) {
            return;
        }
        String cell = mark.kind + Math.round(node.getLat() * 100) + "/" + Math.round(node.getLon() * 66);
        if (perCell.merge(cell, 1, Integer::sum) <= MAX_PER_CELL) {
            GeodataExtractor.write(out, "T", mark.kind, mark.name, "", "", node.getLat(), node.getLon());
            written++;
        }
    }

    long written() {
        return written;
    }
}
