package de.leitstellelive.routing;

import java.util.function.Consumer;
import de.leitstellelive.routing.ImportProgress.Phase;
import com.graphhopper.reader.ReaderElement;
import com.graphhopper.reader.ReaderNode;
import com.graphhopper.reader.ReaderWay;
import com.graphhopper.reader.osm.OSMInputFile;
import com.graphhopper.reader.osm.SkipOptions;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

/**
 * Liest Orte (für die Ortssuche) und eine Auswahl echter Adressen (für Einsatzorte) aus der OSM-Datei.
 * Das Spiel braucht dadurch keinen externen Geocoding-Dienst.
 *
 * <p>Zeilenformat (Tabulator-getrennt): {@code P  Art  Name  PLZ  Einwohner  lat  lon} für Orte und
 * {@code A  Straße  Hausnummer  PLZ  Ort  lat  lon} für Einsatzorte, dazu die Zeilen aus {@link TerrainScan},
 * {@link AddressScan} und {@link BoundaryScan}.
 */
final class GeodataExtractor {

    private static final Set<String> PLACES =
            Set.of("city", "town", "village", "suburb", "hamlet", "borough", "quarter", "neighbourhood");
    /** Deutschlandweit gibt es Millionen Adressen. Pro Rasterzelle (ca. 1 km²) genügt eine Handvoll. */
    private static final int MAX_PER_CELL = 6;

    private GeodataExtractor() {
    }

    static void extract(Path osmFile, Path target, Consumer<Phase> progress) throws Exception {
        AddressScan houses = new AddressScan();
        BoundaryScan boundaries = new BoundaryScan();
        TerrainScan terrain = TerrainScan.of(osmFile, progress, houses::note, boundaries);
        houses.sort();
        progress.accept(Phase.PLACES);
        long places = 0;
        long addresses = 0;
        Map<Long, Integer> perCell = new HashMap<>();
        if (target.toAbsolutePath().getParent() != null) {
            Files.createDirectories(target.toAbsolutePath().getParent());
        }
        try (OSMInputFile in = new OSMInputFile(osmFile.toFile())
                .setWorkerThreads(2).setSkipOptions(new SkipOptions(false, false, true)).open();
             BufferedWriter out = new BufferedWriter(new OutputStreamWriter(
                     new GZIPOutputStream(Files.newOutputStream(target)), StandardCharsets.UTF_8))) {
            ReaderElement element;
            while ((element = in.getNext()) != null) {
                if (element instanceof ReaderWay way) {
                    houses.write(way, out);
                    continue;
                }
                if (!(element instanceof ReaderNode node)) {
                    continue;
                }
                terrain.write(node, out);
                houses.write(node, out);
                boundaries.note(node);
                if (!node.hasTags()) {
                    continue;
                }
                String place = node.getTag("place");
                if (place != null && PLACES.contains(place) && node.getTag("name") != null) {
                    write(out, "P", place, node.getTag("name"), plz(node), population(node), node.getLat(),
                            node.getLon());
                    places++;
                }
                String street = node.getTag("addr:street");
                String number = node.getTag("addr:housenumber");
                String city = node.getTag("addr:city");
                if (street != null && number != null && city != null) {
                    long cell = Math.round(node.getLat() * 100) * 100_000L + Math.round(node.getLon() * 66);
                    if (perCell.merge(cell, 1, Integer::sum) <= MAX_PER_CELL) {
                        write(out, "A", street, number, plz(node), city, node.getLat(), node.getLon());
                        addresses++;
                    }
                }
            }
            boundaries.write(out);
        }
        System.out.printf("Geodaten: %d Orte, %d Einsatzorte, %d Adressen, %d Geländepunkte, %d Einrichtungen und %d Länder und Kreise nach %s geschrieben.%n",
                places, addresses, houses.written(), terrain.written(), terrain.pois(), boundaries.size(), target);
    }

    static String plz(ReaderElement node) {
        String value = node.getTag("addr:postcode", node.getTag("postal_code", ""));
        return value.matches("\\d{5}") ? value : "";
    }

    private static String population(ReaderNode node) {
        String value = node.getTag("population", "0").replaceAll("[^0-9]", "");
        return value.isEmpty() || value.length() > 8 ? "0" : value;
    }

    static void write(BufferedWriter out, String kind, String a, String b, String c, String d,
                      double lat, double lon)
            throws IOException {
        out.write(String.join("\t", kind, clean(a), clean(b), clean(c), clean(d),
                number(lat), number(lon)));
        out.write('\n');
    }

    /** Fünf Nachkommastellen sind gut ein Meter. */
    private static String number(double degrees) {
        return Double.toString(Math.round(degrees * 100_000) / 100_000.0);
    }

    static String clean(String value) {
        String cleaned = value.replaceAll("[\\p{Cntrl}\\\\]", " ").trim();
        return cleaned.length() > 120 ? cleaned.substring(0, 120) : cleaned;
    }
}
