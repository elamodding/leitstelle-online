package de.leitstellelive.routing;

import com.carrotsearch.hppc.LongArrayList;
import com.graphhopper.reader.ReaderElement;
import com.graphhopper.reader.ReaderNode;
import com.graphhopper.reader.ReaderWay;
import java.io.BufferedWriter;
import java.io.IOException;
import java.util.Arrays;

/**
 * Alle Adressen für die Adresssuche. Die meisten hängen in OSM am Umriss eines Gebäudes, dessen Lage nur über seine
 * Punkte bekannt ist. Im ersten Durchgang merkt sich {@link #note} je Gebäude einen Punkt, im zweiten kommt dessen Lage
 * dazu, denn Punkte stehen in der Datei vor den Wegen. Felder statt Karten, weil es in Deutschland über 20 Millionen sind.
 *
 * <p>Zeilenformat: {@code H  Straße  Hausnummer  PLZ  Ort  lat  lon}, Ort und Postleitzahl können fehlen.
 */
final class AddressScan {

    private LongArrayList noted = new LongArrayList();
    private long[] nodes;
    private float[] lats;
    private float[] lons;
    private long written;

    void note(ReaderWay way) {
        if (isAddress(way) && !way.getNodes().isEmpty()) {
            noted.add(way.getNodes().get(0));
        }
    }

    /** Nach dem ersten Durchgang. */
    void sort() {
        nodes = noted.toArray();
        noted = null;
        Arrays.sort(nodes);
        lats = new float[nodes.length];
        lons = new float[nodes.length];
    }

    void write(ReaderNode node, BufferedWriter out) throws IOException {
        int at = Arrays.binarySearch(nodes, node.getId());
        if (at >= 0) {
            // Angrenzende Häuser teilen sich einen Punkt, die Suche braucht nur einen der Einträge.
            lats[at] = (float) node.getLat();
            lons[at] = (float) node.getLon();
        }
        if (isAddress(node)) {
            write(node, node.getLat(), node.getLon(), out);
        }
    }

    void write(ReaderWay way, BufferedWriter out) throws IOException {
        if (!isAddress(way) || way.getNodes().isEmpty()) {
            return;
        }
        int at = Arrays.binarySearch(nodes, way.getNodes().get(0));
        // In einem Ausschnitt kann der Punkt fehlen.
        if (at >= 0 && lats[at] != 0) {
            write(way, lats[at], lons[at], out);
        }
    }

    private void write(ReaderElement e, double lat, double lon, BufferedWriter out) throws IOException {
        GeodataExtractor.write(out, "H", street(e), e.getTag("addr:housenumber"), GeodataExtractor.plz(e),
                e.getTag("addr:city", ""), lat, lon);
        written++;
    }

    private static boolean isAddress(ReaderElement e) {
        return e.hasTags() && e.getTag("addr:housenumber") != null && !street(e).isBlank();
    }

    /** Kleine Dörfer haben oft keine Straßennamen, dort steht der Name des Ortsteils. */
    private static String street(ReaderElement e) {
        return e.getTag("addr:street", e.getTag("addr:place", ""));
    }

    long written() {
        return written;
    }
}
