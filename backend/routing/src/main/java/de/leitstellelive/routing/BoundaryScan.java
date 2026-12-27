package de.leitstellelive.routing;

import com.carrotsearch.hppc.LongLongHashMap;
import com.carrotsearch.hppc.LongObjectHashMap;
import com.graphhopper.reader.ReaderElement;
import com.graphhopper.reader.ReaderNode;
import com.graphhopper.reader.ReaderRelation;
import com.graphhopper.reader.ReaderWay;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import java.util.StringJoiner;

/**
 * Grenzen der Bundesländer, Landkreise und Städte für die Karte.
 *
 * <p>Zeilenformat: {@code R  Art  Name  Nummer} je Gebiet mit den Arten STATE, DISTRICT, CITY (kreisfrei), SEAT (Kreisstadt oder Große
 * Kreisstadt) und TOWN (jede andere Stadt), dazu
 * {@code B  Nummern  Punkte} je Grenzstück. Ein Stück zwischen zwei Gebieten kommt nur einmal vor, deshalb passen die Linien auch
 * nach dem Vereinfachen aneinander. Punkte stehen als {@code Länge Breite}, mit Komma getrennt.
 */
final class BoundaryScan {

    private record Region(String kind, String name) {
    }

    private static final int STATE_LEVEL = 4;
    private static final int DISTRICT_LEVEL = 6;
    private static final int TOWN_LEVEL = 8;

    /** Länder ohne Kreise. Bremen besteht aus zwei kreisfreien Städten, die einzeln in der Datei stehen. */
    private static final Set<String> CITY_STATES = Set.of("Berlin", "Hamburg");

    /** „14 döbeln“, siehe {@code grosse-kreisstaedte.txt}. */
    private static final Set<String> LARGE_DISTRICT_TOWNS = largeDistrictTowns();

    private final List<Region> regions = new ArrayList<>();
    /** Städte warten hier, bis alle Kreise gelesen sind: Erst dann steht fest, welche Kreissitz ist. */
    private List<ReaderRelation> towns = new ArrayList<>();
    /** Punkte, die ein Kreis als seinen Verwaltungssitz angibt. */
    private final Set<Long> seats = new HashSet<>();
    /** Weg → Nummern der Gebiete, die er begrenzt. */
    private final LongObjectHashMap<List<Integer>> ways = new LongObjectHashMap<>();
    private final LongObjectHashMap<long[]> nodes = new LongObjectHashMap<>();
    /** Zwei Zahlen in einer: Länge und Breite auf fünf Nachkommastellen. */
    private final LongLongHashMap points = new LongLongHashMap();

    void note(ReaderRelation relation) {
        String kind = kind(relation);
        if (kind == null) {
            return;
        }
        if (kind.equals("TOWN")) {
            towns.add(relation);
            return;
        }
        if (kind.equals("DISTRICT")) {
            seats.addAll(centres(relation));
        }
        String name = relation.getTag("name", "").trim();
        List<Integer> numbers = new ArrayList<>(List.of(add(kind, name)));
        if (kind.equals("STATE") && CITY_STATES.contains(name)) {
            numbers.add(add("CITY", name));
        }
        note(relation, numbers);
    }

    private int add(String kind, String name) {
        regions.add(new Region(kind, name));
        return regions.size() - 1;
    }

    private void note(ReaderRelation relation, List<Integer> numbers) {
        relation.getMembers().stream().filter(m -> m.getType() == ReaderElement.Type.WAY).forEach(m -> {
            List<Integer> known = ways.get(m.getRef());
            if (known == null) {
                known = new ArrayList<>(3);
                ways.put(m.getRef(), known);
            }
            known.addAll(numbers);
        });
    }

    private static List<Long> centres(ReaderRelation relation) {
        return relation.getMembers().stream().filter(m -> m.getType() == ReaderElement.Type.NODE && "admin_centre".equals(m.getRole()))
                .map(ReaderRelation.Member::getRef).toList();
    }

    /** Eine kreisfreie Stadt steht oft auch noch einmal als Gemeinde in den Daten. */
    private void sortTowns() {
        Set<String> cities = new HashSet<>();
        regions.stream().filter(r -> r.kind.equals("CITY")).forEach(r -> cities.add(r.name));
        for (ReaderRelation town : towns) {
            String name = town.getTag("name", "").trim();
            boolean seat = isDistrictTown(town) || centres(town).stream().anyMatch(seats::contains);
            if ((seat || isTown(town)) && !cities.contains(name)) {
                note(town, List.of(add(seat ? "SEAT" : "TOWN", name)));
            }
        }
        towns = List.of();
    }

    /** Laut Bezeichnung oder Liste. „Kreisfreie Stadt“ und „Große kreisangehörige Stadt“ sind etwas anderes. */
    static boolean isDistrictTown(ReaderElement e) {
        String key = e.getTag("de:amtlicher_gemeindeschluessel", e.getTag("de:regionalschluessel", ""));
        return e.getTag("name:prefix", "").toLowerCase(Locale.ROOT).contains("kreisstadt")
                || key.length() >= 5 && Stream.of(2, 5).anyMatch(n -> LARGE_DISTRICT_TOWNS.contains(key.substring(0, n) + " " + plain(e.getTag("name", ""))));
    }

    private static boolean isTown(ReaderElement e) {
        return e.getTag("name:prefix", "").toLowerCase(Locale.ROOT).contains("stadt")
                || Set.of("town", "city").contains(e.getTag("de:place", e.getTag("place", "")));
    }

    private static String plain(String name) {
        return name.replaceAll("\\(.*|/.*", "").trim().toLowerCase(Locale.ROOT);
    }

    private static Set<String> largeDistrictTowns() {
        Set<String> result = new HashSet<>();
        try (InputStream in = BoundaryScan.class.getResourceAsStream("/grosse-kreisstaedte.txt")) {
            new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.startsWith("#") && !l.isBlank()).forEach(l -> {
                int gap = l.indexOf(' ');
                for (String name : l.substring(gap).split(";")) {
                    result.add(l.substring(0, gap) + " " + plain(name));
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return result;
    }

    /** Erst nach allen Relationen aufrufen. */
    void note(ReaderWay way) {
        if (!towns.isEmpty()) {
            sortTowns();
        }
        if (ways.containsKey(way.getId())) {
            long[] ids = way.getNodes().toArray();
            nodes.put(way.getId(), ids);
            for (long id : ids) {
                points.put(id, 0);
            }
        }
    }

    void note(ReaderNode node) {
        int index = points.indexOf(node.getId());
        if (index >= 0) {
            points.indexReplace(index, pack(node.getLon()) << 32 | pack(node.getLat()));
        }
    }

    /** Nur deutsche Gebiete, an der Grenze liegen in der Datei auch Teile der Nachbarländer. */
    static String kind(ReaderElement e) {
        if (!"administrative".equals(e.getTag("boundary")) || e.getTag("name", "").isBlank()
                || !e.hasTag("de:amtlicher_gemeindeschluessel") && !e.hasTag("de:regionalschluessel") && !e.getTag("ISO3166-2", "").startsWith("DE-")) {
            return null;
        }
        String level = e.getTag("admin_level", "");
        if (level.equals(String.valueOf(STATE_LEVEL))) {
            return "STATE";
        }
        if (level.equals(String.valueOf(TOWN_LEVEL))) {
            return "TOWN";
        }
        if (!level.equals(String.valueOf(DISTRICT_LEVEL))) {
            return null;
        }
        String prefix = e.getTag("name:prefix", "").toLowerCase(Locale.ROOT);
        String name = e.getTag("name", "").toLowerCase(Locale.ROOT);
        if (prefix.contains("kreisfrei") || prefix.contains("stadtkreis")) {
            return "CITY";
        }
        boolean district = prefix.contains("kreis") || prefix.contains("region") || name.contains("kreis") || name.contains("region");
        return !district && (e.getTag("place", "").equals("city") || e.getTag("de:place", "").equals("city") || prefix.contains("stadt")) ? "CITY" : "DISTRICT";
    }

    void write(Writer out) throws IOException {
        for (int i = 0; i < regions.size(); i++) {
            out.write(String.join("\t", "R", regions.get(i).kind, GeodataExtractor.clean(regions.get(i).name), String.valueOf(i), "", "0", "0") + "\n");
        }
        for (var way : nodes) {
            StringJoiner line = new StringJoiner(",");
            int known = 0;
            for (long id : way.value) {
                long point = points.get(id);
                if (point != 0) {
                    line.add(unpack(point >>> 32) + " " + unpack(point & 0xFFFFFFFFL));
                    known++;
                }
            }
            if (known > 1) {
                StringJoiner numbers = new StringJoiner(",");
                ways.get(way.key).forEach(n -> numbers.add(String.valueOf(n)));
                out.write(String.join("\t", "B", numbers.toString(), line.toString(), "", "", "0", "0") + "\n");
            }
        }
    }

    int size() {
        return regions.size();
    }

    private static long pack(double degrees) {
        return Math.round((degrees + 180) * 100_000);
    }

    private static double unpack(long value) {
        return (value - 18_000_000L) / 100_000.0;
    }
}
