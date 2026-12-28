package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.content.Organization;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Was in einem Einsatz stehen darf, den ein Spieler baut, und was er einbringt. Die Vergütung bestimmt nie der Spieler selbst. */
final class OwnMissionRules {

    static final int MIN_SECONDS = 30;
    static final int MAX_WEIGHT = 30;
    private static final int DEFAULT_WEIGHT = 15;
    private static final int MAX_LIST = 12;
    private static final int MAX_FOLLOWING = 5;
    private static final int MAX_READ = 20;
    private static final int MAX_VEHICLES = 40;
    private static final int MAX_PERSONNEL = 300;
    private static final int MAX_AMOUNT = 1_000_000;
    private static final int CREW = 6;
    private static final int MAX_TRAINED = 20;
    private static final int MAX_PERSONS = 10;
    /** Weniger hat jedes Löschfahrzeug vielfach, damit wäre die Arbeit im Nu getan. */
    private static final int MIN_PUMP = 400;
    private static final List<String> FIELDS = List.of("keyword", "org", "description", "call", "requirements", "durationSeconds", "unlock",
            "locationTypes", "weight", "reinforcements", "escalations", "patients", "prisoners", "weather", "procedure", "extras");

    /** Mengen, die ein Einsatz verlangen kann, mit ihrer Bezeichnung. */
    static final Map<String, String> CAPABILITIES = new LinkedHashMap<>();

    static {
        CAPABILITIES.put("water", "Liter Löschwasser");
        CAPABILITIES.put("pump", "Liter pro Minute Pumpenleistung");
        CAPABILITIES.put("foam", "Liter Schaummittel");
        CAPABILITIES.put("powder", "Kilogramm Löschpulver");
        CAPABILITIES.put("co2", "Kilogramm Kohlendioxid");
        CAPABILITIES.put("search", "Punkte Suchleistung");
        CAPABILITIES.put("tow", "Plätze zum Abschleppen");
        CAPABILITIES.put("care", "Plätze zur Betreuung");
        CAPABILITIES.put("evac", "Plätze zur Evakuierung");
        CAPABILITIES.put("meals", "warme Mahlzeiten");
        CAPABILITIES.put("drinkwater", "Liter Trinkwasser");
        CAPABILITIES.put("fuel", "Liter Kraftstoff");
        CAPABILITIES.put("bridge", "Meter Brücke");
    }

    private OwnMissionRules() {
    }

    /**
     * Nur bekannte Felder, mit eigenem Schlüssel, einheitlichen Bezeichnungen und ausgerechneter Vergütung.
     *
     * Was der Spieler als Vergütung mitschickt, zählt nicht.
     */
    static ObjectNode clean(JsonNode input, String key, double creditsFactor, Fleet fleet) {
        ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.put("key", key);
        for (String field : FIELDS) {
            JsonNode value = input.path(field);
            if (!value.isMissingNode() && !value.isNull() && !(value.isArray() && value.isEmpty() && !field.equals("requirements") && !field.equals("locationTypes"))) {
                result.set(field, value.deepCopy());
            }
        }
        if (!result.path("unlock").isObject()) {
            result.putObject("unlock");
        }
        if (!result.path("requirements").isArray()) {
            result.putArray("requirements");
        }
        if (!result.path("locationTypes").isArray()) {
            result.putArray("locationTypes");
        }
        result.put("weight", Math.max(1, Math.min(MAX_WEIGHT, result.path("weight").asInt(DEFAULT_WEIGHT))));
        label(result.path("requirements"));
        Pay pay = pay(result, creditsFactor, fleet);
        int i = 0;
        for (JsonNode more : result.path("reinforcements")) {
            if (more instanceof ObjectNode node) {
                label(node.path("requirements"));
                node.put("credits", pay.reinforcements.get(i));
            }
            i++;
        }
        result.put("credits", pay.credits);
        return result;
    }

    private static void label(JsonNode requirements) {
        for (JsonNode r : requirements) {
            if (r instanceof ObjectNode node && node.path("type").asText().equals("capability")) {
                node.put("label", CAPABILITIES.getOrDefault(node.path("key").asText(), ""));
            }
        }
    }

    /** Was die Fahrzeuge des Spiels können. */
    interface Fleet {
        /** Ob ein Fahrzeug beide Funktionen zugleich erfüllen kann. */
        boolean together(String role, String other);

        /** So viel bringt das stärkste Fahrzeug mit seinem Anhänger oder Aufbau von einer Menge mit, 0 = keins. */
        long most(String capability);
    }

    /** @param label wofür @param credits gerundet auf ganze Credits */
    public record Part(String label, long credits) {
    }

    /** @param reinforcements zusätzliche Vergütung je Nachforderung, in ihrer Reihenfolge */
    public record Pay(long credits, List<Part> parts, List<Long> reinforcements) {
    }

    /**
     * Übliche Vergütung eines Einsatzes dieser Größe. Die Zahlen beschreiben die mitgelieferten Einsätze: so viel je Fahrzeug, je Minute,
     * je Ausbildung und je Verletztem.
     */
    static Pay pay(JsonNode data, double factor, Fleet fleet) {
        double units = units(data.path("requirements"), fleet);
        double minutes = Math.max(0, Math.min(86_400, data.path("durationSeconds").asInt())) / 60.0;
        long trained = count(data.path("requirements"), "training", MAX_TRAINED);
        Map<String, Double> parts = new LinkedHashMap<>();
        parts.put((long) units == 1 ? "1 Fahrzeug" : (long) units + " Fahrzeuge", 490 * units);
        parts.put("Arbeit am Einsatzort", minutes * (135 + 9.6 * units));
        parts.put("Ausbildungen", 105.0 * trained);
        parts.put("Verletzte", people(data.path("patients"), 45));
        parts.put("Festgenommene", people(data.path("prisoners"), 0));
        List<Long> more = new ArrayList<>();
        for (JsonNode r : data.path("reinforcements")) {
            more.add(round(300 * units(r.path("requirements"), fleet) * factor));
        }
        return new Pay(round(parts.values().stream().mapToDouble(Double::doubleValue).sum() * factor),
                parts.entrySet().stream().map(e -> new Part(e.getKey(), Math.round(e.getValue() * factor))).filter(e -> e.credits > 0).toList(), more);
    }

    /** Was Personen im Mittel einbringen: Ist es unwahrscheinlich, dass jemand da ist, zählt es entsprechend weniger. */
    private static double people(JsonNode group, double further) {
        int max = Math.min(MAX_PERSONS, group.path("max").asInt());
        if (max <= 0) {
            return 0;
        }
        int min = Math.max(1, Math.min(max, group.path("min").asInt()));
        double probability = Math.max(0, Math.min(1, group.path("probability").asDouble(1)));
        return probability * (165 + further * ((min + max) / 2.0 - 1));
    }

    /** Mehr nimmt das Spiel gar nicht erst an, sonst dauert schon das Ausrechnen zu lange. */
    static boolean isTooLong(JsonNode data) {
        if (data.path("requirements").size() > MAX_READ || data.path("reinforcements").size() > MAX_READ) {
            return true;
        }
        for (JsonNode more : data.path("reinforcements")) {
            if (more.path("requirements").size() > MAX_READ) {
                return true;
            }
        }
        return false;
    }

    private static long round(double credits) {
        return Math.max(0, Math.min(1_000_000, 50 * Math.round(credits / 50)));
    }

    /** So viele Fahrzeuge braucht es mindestens: für die Funktionen, für die Leute und für die größte verlangte Menge. */
    private static double units(JsonNode requirements, Fleet fleet) {
        double crews = Math.ceil(count(requirements, "personnel", MAX_PERSONNEL) / (double) CREW);
        return Math.max(1, Math.max(vehicles(requirements, fleet), Math.max(crews, carriers(requirements, fleet))));
    }

    /** So viele der stärksten Fahrzeuge bringen die verlangten Mengen mit. Dasselbe Fahrzeug kann mehrere mitbringen, deshalb zählt nur die größte. */
    private static long carriers(JsonNode requirements, Fleet fleet) {
        long result = 0;
        for (JsonNode r : requirements) {
            if (r.path("type").asText().equals("capability")) {
                long most = fleet.most(r.path("key").asText());
                long amount = Math.max(0, Math.min(MAX_AMOUNT, r.path("amount").asLong()));
                result = Math.max(result, most > 0 ? (amount + most - 1) / most : 0);
            }
        }
        return Math.min(MAX_VEHICLES, result);
    }

    /** Kann ein Fahrzeug zwei verlangte Funktionen zugleich erfüllen, zählt nur die mit der größeren Anzahl. */
    private static long vehicles(JsonNode requirements, Fleet fleet) {
        Map<String, Long> wanted = new TreeMap<>();
        for (JsonNode r : requirements) {
            if (r.path("type").asText().equals("vehicle")) {
                wanted.merge(r.path("role").asText(), Math.max(0, Math.min(MAX_VEHICLES, r.path("count").asLong())), Math::max);
            }
        }
        List<String> apart = new ArrayList<>();
        long sum = 0;
        for (String role : wanted.keySet().stream().sorted((a, b) -> Long.compare(wanted.get(b), wanted.get(a))).toList()) {
            if (apart.stream().noneMatch(other -> fleet.together(role, other))) {
                apart.add(role);
                sum += wanted.get(role);
            }
        }
        return Math.min(MAX_VEHICLES, sum);
    }

    /** Größere Zahlen passen nicht in die Felder, mit denen das Spiel rechnet. */
    private static boolean isHuge(JsonNode node) {
        if (node.isNumber()) {
            return !(Math.abs(node.asDouble()) <= MAX_AMOUNT);
        }
        for (JsonNode child : node) {
            if (isHuge(child)) {
                return true;
            }
        }
        return false;
    }

    private static long count(JsonNode requirements, String type, long max) {
        long sum = 0;
        for (JsonNode r : requirements) {
            sum += r.path("type").asText().equals(type) ? Math.max(0, Math.min(max, r.path("count").asLong())) : 0;
        }
        return Math.min(max, sum);
    }

    /** Alle Texte, die andere Spieler zu sehen bekommen. */
    static String[] texts(JsonNode data) {
        List<String> result = new ArrayList<>(List.of(data.path("keyword").asText(), data.path("description").asText()));
        for (String field : List.of("opening", "caller", "what", "count", "injuries")) {
            result.add(data.path("call").path(field).asText());
        }
        data.path("reinforcements").forEach(r -> result.add(r.path("text").asText()));
        return result.toArray(String[]::new);
    }

    /**
     * Was dem Einsatz noch fehlt, in Worten für den Spieler. Verweise und Feinheiten prüft danach {@code ContentService.checkMission}.
     *
     * @param templates Schlüssel der gewöhnlichen Einsätze, zu denen er sich entwickeln kann
     * @return {@code null}, wenn alles da ist
     */
    static String problem(JsonNode data, int maxSeconds, Set<String> templates) {
        if (isHuge(data)) {
            return "Eine Zahl ist zu groß.";
        }
        if (blank(data, "keyword", 3, 100)) {
            return "Gib dem Einsatz ein Stichwort mit 3 bis 100 Zeichen.";
        }
        if (Organization.of(data.path("org").asText()) == null) {
            return "Wähle eine Organisation.";
        }
        if (blank(data, "description", 20, 600)) {
            return "Beschreibe die Lage mit 20 bis 600 Zeichen.";
        }
        String needs = requirements(data.path("requirements"));
        if (needs != null) {
            return needs;
        }
        int seconds = data.path("durationSeconds").asInt();
        if (seconds < MIN_SECONDS || seconds > maxSeconds) {
            return "Die Arbeit am Einsatzort dauert zwischen " + MIN_SECONDS + " Sekunden und " + maxSeconds / 60 + " Minuten.";
        }
        for (String group : List.of("patients", "prisoners")) {
            JsonNode persons = data.path(group);
            if (persons.isObject() && (persons.path("treatmentSeconds").asInt() < 10 || persons.path("treatmentSeconds").asInt() > 1800)) {
                return "Die Versorgung einer Person dauert zwischen 10 Sekunden und 30 Minuten.";
            }
            if (persons.isObject() && persons.path("max").asInt() > MAX_PERSONS) {
                return "Mehr als " + MAX_PERSONS + " Personen gehen nicht.";
            }
        }
        if (data.path("patients").isObject() && data.path("patients").path("departments").isEmpty()) {
            return "Wähle für die Verletzten mindestens eine Fachabteilung.";
        }
        if (data.path("unlock").path("buildings").isEmpty() && data.path("unlock").path("anyBuildings").isEmpty()) {
            return "Wähle mindestens ein Gebäude, bei dem der Einsatz entsteht.";
        }
        if (data.path("locationTypes").isEmpty()) {
            return "Wähle mindestens eine Art von Ort.";
        }
        return following(data, templates);
    }

    private static String following(JsonNode data, Set<String> templates) {
        if (data.path("reinforcements").size() > MAX_FOLLOWING || data.path("escalations").size() > MAX_FOLLOWING) {
            return "Mehr als " + MAX_FOLLOWING + " Nachforderungen oder Entwicklungen gehen nicht.";
        }
        for (JsonNode more : data.path("reinforcements")) {
            if (blank(more, "text", 5, 300)) {
                return "Jede Nachforderung braucht eine Rückmeldung mit 5 bis 300 Zeichen.";
            }
            String needs = requirements(more.path("requirements"));
            if (needs != null) {
                return "Nachforderung: " + needs;
            }
        }
        for (JsonNode next : data.path("escalations")) {
            if (!templates.contains(next.path("template").asText())) {
                return "Wähle, wozu sich der Einsatz entwickeln kann.";
            }
        }
        JsonNode call = data.path("call");
        if (call.isObject()) {
            for (String field : List.of("opening", "caller", "what", "count")) {
                if (call.path(field).asText().isBlank()) {
                    return "Im Notruf fehlt noch ein Text.";
                }
            }
            if (data.path("patients").isObject() && call.path("injuries").asText().isBlank()) {
                return "Im Notruf fehlt, welche Verletzungen es gibt.";
            }
            if (call.path("similar").size() > MAX_LIST) {
                return "Mehr als " + MAX_LIST + " ähnliche Einsätze gehen nicht.";
            }
            for (JsonNode similar : call.path("similar")) {
                if (!templates.contains(similar.asText())) {
                    return "Einen der ähnlichen Einsätze gibt es nicht mehr.";
                }
            }
        }
        return null;
    }

    private static String requirements(JsonNode list) {
        if (list.isEmpty()) {
            return "Lege fest, welche Fahrzeuge oder Kräfte gebraucht werden.";
        }
        if (list.size() > MAX_LIST) {
            return "Mehr als " + MAX_LIST + " Anforderungen gehen nicht.";
        }
        long vehicles = 0;
        Set<String> known = new HashSet<>();
        for (JsonNode r : list) {
            if (!known.add(r.path("type").asText() + " " + r.path("role").asText() + r.path("org").asText() + r.path("key").asText())) {
                return "Eine Anforderung steht doppelt da. Trag stattdessen eine größere Anzahl ein.";
            }
            switch (r.path("type").asText()) {
                case "vehicle" -> vehicles += r.path("count").asLong();
                case "personnel" -> {
                    if (r.path("count").asLong() > MAX_PERSONNEL) {
                        return "Mehr als " + MAX_PERSONNEL + " Einsatzkräfte gehen nicht.";
                    }
                }
                case "training" -> {
                    if (r.path("count").asLong() > MAX_TRAINED) {
                        return "Mehr als " + MAX_TRAINED + " Ausgebildete gehen nicht.";
                    }
                }
                case "capability" -> {
                    if (!CAPABILITIES.containsKey(r.path("key").asText())) {
                        return "Wähle, welche Ausstattung gebraucht wird.";
                    }
                    if (r.path("amount").asLong() > MAX_AMOUNT) {
                        return "Die verlangte Menge ist zu groß.";
                    }
                    if (r.path("key").asText().equals("pump") && r.path("amount").asLong() < MIN_PUMP) {
                        return "Verlange mindestens " + MIN_PUMP + " Liter pro Minute Pumpenleistung.";
                    }
                }
                default -> {
                    return "Eine Anforderung ist unvollständig.";
                }
            }
        }
        return vehicles > MAX_VEHICLES ? "Mehr als " + MAX_VEHICLES + " Fahrzeuge gehen nicht." : null;
    }

    private static boolean blank(JsonNode data, String field, int min, int max) {
        int length = data.path(field).asText().strip().length();
        return length < min || length > max;
    }
}
