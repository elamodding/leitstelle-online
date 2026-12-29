package de.leitstellelive.vehicles;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.geo.FederalStates;
import de.leitstellelive.routing.LatLon;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Funkrufnamen nach Landesschema. Ein Muster besteht aus Text und Platzhaltern: {@code {ort}}, {@code {wache}} (Nummer
 * der Wache), {@code {kennung}} (Funkkennung des Typs in diesem Bundesland), {@code {typ}} (Kurzname) und {@code {nr}} (laufende Nummer).
 * {@code {wache:2}} füllt Zahlen mit Nullen auf. {@code {kennwort}} ist das Wort des nächsten Orts aus der Liste des Landes,
 * zum Beispiel „Hanno“ für die Polizei in Hannover, und {@code {folge}} erst ab dem zweiten Fahrzeug eine Nummer.
 *
 * <p>Mit {@code {ov}} gelten die Regeln des THW: Die Funkrufnamen sind über alle Spieler eindeutig. Der zweite Standort an
 * einem Ort heißt {@code 2/}, in Städten der Großstadtregelung hat schon der erste eine Nummer. Ein Typ kann mehrere
 * Kennungen haben, mit Komma getrennt, und jedes Fahrzeug bekommt die erste freie. Danach folgt eine Ordnungsnummer.
 */
@Service
public class CallsignService {

    /**
     * @param patterns Muster je Organisation, dazu eigene für SEG und Hubschrauber
     * @param codes    Funkkennung je Fahrzeugtyp in diesem Bundesland, ohne Eintrag gilt die allgemeine des Typs
     * @param words    Kennwörter nach Ort, je Muster eine Liste
     */
    public record Scheme(String key, String name, Map<String, String> patterns, Map<String, String> codes, Map<String, List<Word>> words) {
    }

    /** Kennwort einer Dienststelle. Ohne Lage sucht {@link #save} den Ort in den Kartendaten. */
    public record Word(String place, String word, Double lat, Double lon) {

        private double distance(LatLon p) {
            double x = (lon - p.lon()) * Math.cos(Math.toRadians(p.lat()));
            return Math.hypot(lat - p.lat(), x) * KM_PER_DEGREE;
        }
    }

    /** Was an einer Wache gilt: das Schema des Spielers oder des Bundeslands. */
    record Naming(Map<String, String> patterns, Map<String, String> codes, Map<String, List<Word>> words, LatLon station) {

        private String pattern(VehicleType type) {
            return patterns.getOrDefault(type.callsignGroup(), DEFAULTS.getOrDefault(type.callsignGroup(), DEFAULTS.get("fire")));
        }

        /** Das Kennwort der nächsten Dienststelle. Gibt es keins, steht dort wie bisher die Organisation mit dem Ort. */
        private String word(VehicleType type, String place) {
            String group = type.callsignGroup();
            List<Word> list = words.getOrDefault(group, List.of());
            if (list.isEmpty() && group.equals(HIGHWAY)) {
                list = words.getOrDefault("police", List.of());
            }
            double reach = group.equals("air") ? AIR_REACH_KM : Double.MAX_VALUE;
            return list.stream().filter(w -> w.distance(station) <= reach).min(Comparator.comparingDouble(w -> w.distance(station)))
                    .map(Word::word).orElseGet(() -> general(group) + " " + place);
        }

        /** Beim THW ist jeder Name im ganzen Spiel einmalig. */
        boolean shared(VehicleType type) {
            return pattern(type).contains("{ov}");
        }
    }

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]*)}");
    private static final Pattern KNOWN = Pattern.compile("ort|ov|typ|kennung|kennwort|folge|(wache|nr)(:[1-4])?");
    private static final String HIGHWAY = "highway-police";
    private static final double KM_PER_DEGREE = 111.2;
    /** Weiter weg steht ein anderer Hubschrauber, die Nummer passt dann nicht mehr. */
    private static final double AIR_REACH_KM = 25;
    private static final int MAX_WORDS = 300;
    /** Muster für alles, wozu ein Schema nichts sagt, zum Beispiel weil es die Organisation damals noch nicht gab. */
    private static final Map<String, String> DEFAULTS = Map.ofEntries(standard("fire", "Florian"), standard("ems", "Rettung"),
            standard("police", "Polizei"), standard(HIGHWAY, "Autobahnpolizei"), Map.entry("thw", "Heros {ort} {ov}{kennung}"), standard("seg", "Katastrophenschutz"),
            standard("water", "Wasserrettung"), standard("mountain", "Bergrettung"), standard("sea", "Seenotrettung"),
            Map.entry("air", "Christoph {ort} {nr}"), Map.entry("police-air", "Polizeihubschrauber {ort} {nr}"),
            standard("water-police", "Wasserschutzpolizei"), standard("care", "Krisenintervention"),
            standard("bundeswehr", "Bundeswehr"), standard("pioneers", "Pionier"), standard("military-police", "Feldjäger"),
            Map.entry("sar", "SAR {ort} {nr}"), standard("federal-police", "Bundespolizei"),
            Map.entry("federal-air", "Bundespolizeihubschrauber {ort} {nr}"), standard("customs", "Zoll"),
            standard("eod", "Räumdienst"), standard("towing", "Abschleppdienst"));
    /** Kennwörter der Muster bis 0.74. */
    private static final Set<String> WORDS = DEFAULTS.keySet().stream().map(CallsignService::general).collect(Collectors.toCollection(HashSet::new));

    static {
        WORDS.add("Rettungshubschrauber");
    }
    private static final Pattern CODE = Pattern.compile("[\\p{L}\\d .,/-]{0,20}");
    private static final int MAX_LENGTH = 60;
    private static final int LOCK = 4_920;
    /** Ziffern der Nummer in den Städten, in denen jeder Ortsverband eine hat. */
    private static final Map<String, Integer> CITIES = Map.of("Berlin", 2, "Hamburg", 1, "Köln", 1);
    private static final TypeReference<Map<String, String>> PATTERNS = new TypeReference<>() {
    };

    private static final TypeReference<Map<String, List<Word>>> WORD_LISTS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final FederalStates states;
    private final List<Scheme> standards;

    CallsignService(JdbcClient db, Json json, FederalStates states) {
        this.db = db;
        this.json = json;
        this.states = states;
        this.standards = readStandards(json);
    }

    public List<Scheme> schemes() {
        return db.sql("SELECT * FROM callsign_schemes ORDER BY name").query((rs, i) -> new Scheme(rs.getString("key"),
                rs.getString("name"), complete(json.read(rs.getString("patterns_json"), PATTERNS)),
                json.read(rs.getString("codes_json"), PATTERNS), json.read(rs.getString("words_json"), WORD_LISTS))).list();
    }

    /** Wie es ausgeliefert wird, zum Zurücksetzen. */
    public List<Scheme> standards() {
        return standards;
    }

    private static List<Scheme> readStandards(Json json) {
        try (InputStream in = new ClassPathResource("seed/callsigns.json").getInputStream()) {
            return json.read(new String(in.readAllBytes(), StandardCharsets.UTF_8), new TypeReference<List<Scheme>>() {
            }).stream().map(s -> new Scheme(s.key, s.name, complete(s.patterns), s.codes, s.words)).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<String, String> complete(Map<String, String> patterns) {
        Map<String, String> result = new HashMap<>(DEFAULTS);
        result.putAll(patterns);
        return result;
    }

    /** „Polizei“, „Zoll“ und so weiter, wie im allgemeinen Muster. */
    private static String general(String group) {
        String pattern = DEFAULTS.getOrDefault(group, DEFAULTS.get("fire"));
        return pattern.substring(0, pattern.indexOf(" {"));
    }

    private static Map.Entry<String, String> standard(String group, String name) {
        return Map.entry(group, name + " {ort} {wache}/{kennung}-{nr}");
    }

    /** @param words Kennwörter nach Ort, {@code null} lässt sie, wie sie sind */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(String key, Map<String, String> patterns, Map<String, String> codes, Map<String, List<Word>> words) {
        if (!patterns.keySet().equals(DEFAULTS.keySet())) {
            throw ApiException.badRequest("Jede Organisation braucht genau ein Muster.");
        }
        patterns.values().forEach(CallsignService::check);
        // Kennungen gelöschter Fahrzeugtypen fallen weg.
        Map<String, String> kept = new TreeMap<>(codes);
        kept.keySet().retainAll(Set.copyOf(db.sql("SELECT key FROM vehicle_types").query(String.class).list()));
        // Leer heißt: allgemeine Kennung des Typs.
        if (kept.values().stream().anyMatch(c -> c == null || !CODE.matcher(c).matches())) {
            throw ApiException.badRequest("Eine Funkkennung hat höchstens 20 Zeichen: Buchstaben, Ziffern, Leerzeichen, Punkt, Komma, Schrägstrich und Bindestrich.");
        }
        if (db.sql("UPDATE callsign_schemes SET patterns_json = :patterns::jsonb, codes_json = :codes::jsonb, "
                        + "words_json = coalesce(:words::jsonb, words_json) WHERE key = :key")
                .param("words", words == null ? null : json.write(located(key, words))).param("patterns", json.write(patterns)).param("codes", json.write(kept)).param("key", key).update() == 0) {
            throw ApiException.notFound("Dieses Schema gibt es nicht.");
        }
    }

    private Map<String, List<Word>> located(String key, Map<String, List<Word>> words) {
        if (!DEFAULTS.keySet().containsAll(words.keySet())) {
            throw ApiException.badRequest("Kennwörter gibt es nur für die Bereiche mit eigenem Muster.");
        }
        Map<String, List<Word>> result = new TreeMap<>();
        words.forEach((group, list) -> {
            if (list == null || list.size() > MAX_WORDS) {
                throw ApiException.badRequest("Je Bereich sind höchstens " + MAX_WORDS + " Kennwörter möglich.");
            }
            result.put(group, list.stream().map(w -> located(key, w)).toList());
        });
        return result;
    }

    private Word located(String key, Word w) {
        if (w == null || w.place == null || w.place.isBlank() || w.place.length() > 80 || w.word == null || w.word.isBlank() || w.word.length() > 30
                || w.word.matches(".*[{}<>\\p{Cntrl}].*")) {
            throw ApiException.badRequest("Ein Kennwort braucht einen Ort und ein Wort mit höchstens 30 Zeichen.");
        }
        String place = w.place.strip();
        String word = w.word.strip();
        if (w.lat != null && w.lon != null) {
            if (!(Math.abs(w.lat) <= 90 && Math.abs(w.lon) <= 180)) {
                throw ApiException.badRequest("Die Lage von „" + place + "“ stimmt nicht.");
            }
            return new Word(place, word, w.lat, w.lon);
        }
        // Manche Namen gibt es mehrfach: erst der Ort in diesem Land, dann der größte.
        List<LatLon> found = db.sql("SELECT ST_Y(geom::geometry), ST_X(geom::geometry) FROM places WHERE lower(name) = lower(:name) ORDER BY population DESC LIMIT 50")
                .param("name", place).query((rs, i) -> new LatLon(rs.getDouble(1), rs.getDouble(2))).list();
        LatLon at = found.stream().filter(p -> states.at(p).orElse("").equals(key)).findFirst().or(() -> found.stream().findFirst())
                .orElseThrow(() -> ApiException.badRequest("Den Ort „" + place + "“ kennt die Karte nicht. Prüfe die Schreibweise."));
        return new Word(place, word, at.lat(), at.lon());
    }

    private static void check(String pattern) {
        if (pattern == null || pattern.isBlank() || pattern.length() > 80) {
            throw ApiException.badRequest("Ein Muster braucht zwischen 1 und 80 Zeichen.");
        }
        Matcher matcher = PLACEHOLDER.matcher(pattern);
        boolean numbered = false;
        while (matcher.find()) {
            if (!KNOWN.matcher(matcher.group(1)).matches()) {
                throw ApiException.badRequest("Unbekannter Platzhalter: " + matcher.group());
            }
            numbered |= matcher.group(1).startsWith("nr") || matcher.group(1).equals("ov") || matcher.group(1).equals("folge");
        }
        if (!numbered || PLACEHOLDER.matcher(pattern).replaceAll("").matches(".*[{}].*")) {
            throw ApiException.badRequest("Das Muster braucht den Platzhalter {nr}, {folge} oder {ov} und nur vollständige Klammern.");
        }
    }

    Naming naming(long userId, LatLon station) {
        // Ein unbekanntes Schema gilt wie keines: Dann entscheidet die Lage der Wache.
        return db.sql("SELECT s.* FROM users u JOIN callsign_schemes s ON s.key IN (u.settings_json ->> 'callsignScheme', :state) "
                        + "WHERE u.id = :id ORDER BY s.key = coalesce(u.settings_json ->> 'callsignScheme', '') DESC LIMIT 1")
                .param("id", userId).param("state", states.at(station).orElse(""))
                .query((rs, i) -> new Naming(json.read(rs.getString("patterns_json"), PATTERNS), json.read(rs.getString("codes_json"), PATTERNS),
                        json.read(rs.getString("words_json"), WORD_LISTS), station))
                .optional().orElse(new Naming(Map.of(), Map.of(), Map.of(), station));
    }

    /**
     * Der nächste freie Funkrufname an dieser Wache.
     *
     * @param used Namen, die der Spieler schon vergeben hat
     */
    String suggest(Naming naming, long userId, long buildingId, VehicleType type, String place, long stationNumber, Set<String> used) {
        String pattern = naming.pattern(type);
        String own = naming.codes.getOrDefault(type.key(), "");
        String[] codes = (own.isBlank() ? type.radioCode() : own).split("\\s*,\\s*");
        if (naming.shared(type)) {
            return shared(pattern, userId, buildingId, type, codes, place, stationNumber);
        }
        // Manche Länder sagen statt einer Kennzahl den Fahrzeugtyp an, dann steht dort dessen Kurzform.
        String spoken = own.isBlank() || pattern.contains("{kennung}") ? type.shortName() : codes[0];
        String word = pattern.contains("{kennwort}") ? naming.word(type, place) : "";
        for (int number = 1; ; number++) {
            String result = name(pattern, place, Map.of("typ", spoken, "kennung", codes[0], "kennwort", word,
                    "wache", Long.toString(stationNumber), "nr", Integer.toString(number), "folge", number == 1 ? "" : "-" + number, "ov", ""));
            if (!used.contains(result)) {
                return result;
            }
        }
    }

    /**
     * Erkennt Namen, die das Spiel bis 0.74 von selbst vergeben hat: das Kennwort, ein Ort des Spielers und dahinter Wache,
     * Kennung des Typs und laufende Nummer. Alles andere hat der Spieler selbst geschrieben.
     */
    static boolean givenByGame(String callsign, VehicleType type, Set<String> places) {
        for (String place : places) {
            int at = callsign.indexOf(" " + place + " ");
            if (at > 0 && WORDS.contains(callsign.substring(0, at))) {
                String rest = callsign.substring(at + place.length() + 2);
                if (rest.matches("\\d+") || rest.matches("\\d+ " + Pattern.quote(type.shortName()) + " \\d+")
                        || Stream.of(type.radioCode().split("\\s*,\\s*")).anyMatch(code -> rest.matches("\\d+[/-]" + Pattern.quote(code) + "[/-]\\d+"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Namen in den Kopien der Social-Media-Accounts zählen nur dort, sonst nähmen sie den echten Fahrzeugen die Namen weg. */
    private static final String TAKEN = "SELECT EXISTS (SELECT 1 FROM vehicles v JOIN users u ON u.id = v.user_id WHERE v.callsign = :name "
            + "AND (u.session_owner_id IS NULL OR u.id = :user) AND v.id <> :id)";

    /** Funkrufnamen des THW gibt es im ganzen Spiel nur einmal, auch von Hand vergebene. */
    void requireFree(long vehicleId, String callsign) {
        if (!free(vehicleId, callsign)) {
            throw ApiException.conflict("Diesen Funkrufnamen gibt es schon. Beim THW ist jeder im ganzen Spiel einmalig.");
        }
    }

    boolean free(long vehicleId, String callsign) {
        if (!unique(callsign)) {
            return true;
        }
        lock(callsign);
        return !db.sql(TAKEN).param("name", callsign).param("id", vehicleId)
                .param("user", db.sql("SELECT user_id FROM vehicles WHERE id = :id").param("id", vehicleId).query(Long.class).single())
                .query(Boolean.class).single();
    }

    /** Solange die Transaktion läuft, vergibt niemand sonst einen Namen, den es nur einmal geben darf. */
    public void lock(String callsign) {
        if (unique(callsign)) {
            db.sql("SELECT pg_advisory_xact_lock(:lock)").param("lock", LOCK).query((rs, i) -> i).list();
        }
    }

    private static boolean unique(String callsign) {
        return callsign.regionMatches(true, 0, "Heros ", 0, 6);
    }

    /**
     * Welche dieser Namen es nur einmal geben darf und schon gibt.
     *
     * @param except Wache, deren Fahrzeuge nicht zählen, {@code null} ohne
     */
    public List<String> taken(long userId, List<String> names, Long except) {
        List<String> asked = names.stream().filter(CallsignService::unique).toList();
        if (asked.isEmpty()) {
            return List.of();
        }
        Set<String> found = Set.copyOf(db.sql("SELECT DISTINCT v.callsign FROM vehicles v JOIN users u ON u.id = v.user_id WHERE v.callsign IN (:names) "
                        + "AND (u.session_owner_id IS NULL OR u.id = :user) AND v.building_id <> :except")
                .param("names", asked).param("user", userId).param("except", except == null ? 0L : except).query(String.class).list());
        return asked.stream().filter(found::contains).toList();
    }

    private String shared(String pattern, long userId, long buildingId, VehicleType type, String[] codes, String place, long stationNumber) {
        // Zwei Spieler, die gleichzeitig kaufen, bekämen sonst denselben Namen.
        db.sql("SELECT pg_advisory_xact_lock(:lock)").param("lock", LOCK).query((rs, i) -> i).list();
        int ov = radioNumber(userId, buildingId, place);
        Integer digits = CITIES.get(place);
        String prefix = digits == null && ov == 1 ? "" : "0".repeat(Math.max(0, (digits == null ? 1 : digits)
                - Integer.toString(ov).length())) + ov + "/";
        for (int number = 1; ; number++) {
            for (String code : codes) {
                String result = name(pattern, place, Map.of("typ", type.shortName(), "kennung", code, "ov", prefix,
                        "wache", Long.toString(stationNumber), "nr", Integer.toString(number)));
                if (number > 1 && !pattern.contains("{nr")) {
                    result += "-" + number;
                }
                if (!db.sql(TAKEN).param("name", result).param("id", 0).param("user", userId)
                        .query(Boolean.class).single()) {
                    return result;
                }
            }
        }
    }

    /** Kleinste freie Nummer unter allen Standorten dieser Organisation mit demselben Ort. Sie bleibt, solange der Standort steht. */
    private int radioNumber(long userId, long buildingId, String place) {
        return db.sql("SELECT radio_number FROM buildings WHERE id = :id AND radio_number IS NOT NULL").param("id", buildingId)
                .query(Integer.class).optional().orElseGet(() -> {
                    Set<Integer> taken = Set.copyOf(db.sql("""
                            SELECT DISTINCT b.radio_number FROM buildings b JOIN building_types t ON t.id = b.type_id
                                LEFT JOIN users u ON u.id = b.user_id
                            WHERE b.radio_number IS NOT NULL AND (u.session_owner_id IS NULL OR u.id = :user) AND coalesce(nullif(b.place, ''), b.name) = :place AND t.org =
                                (SELECT t.org FROM buildings b JOIN building_types t ON t.id = b.type_id WHERE b.id = :id)""")
                            .param("place", place).param("id", buildingId).param("user", userId).query(Integer.class).list());
                    int free = 1;
                    while (taken.contains(free)) {
                        free++;
                    }
                    db.sql("UPDATE buildings SET radio_number = :number WHERE id = :id")
                            .param("number", free).param("id", buildingId).update();
                    return free;
                });
    }

    /** Nur der Ortsname kann sehr lang sein, die Nummern am Ende müssen bleiben. */
    private static String name(String pattern, String place, Map<String, String> values) {
        Map<String, String> all = new HashMap<>(values);
        all.put("ort", place);
        String result = fill(pattern, all);
        if (result.length() > MAX_LENGTH) {
            all.put("ort", place.substring(0, Math.max(1, place.length() - (result.length() - MAX_LENGTH))).trim());
            result = fill(pattern, all);
        }
        return result;
    }

    static String fill(String pattern, Map<String, String> values) {
        return PLACEHOLDER.matcher(pattern).replaceAll(match -> {
            String[] parts = match.group(1).split(":");
            String value = values.getOrDefault(parts[0], "");
            int width = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            return Matcher.quoteReplacement("0".repeat(Math.max(0, width - value.length())) + value);
        });
    }
}
