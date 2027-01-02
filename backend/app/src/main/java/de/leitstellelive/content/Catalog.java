package de.leitstellelive.content;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Gebäude-, Fahrzeug- und Einsatztypen aus der Datenbank, im Speicher gehalten. */
@Component
public class Catalog {

    /** {@code capacity} ist die Grundausstattung, dazu kommen gekaufte Erweiterungen. */
    public record BuildingType(long id, String key, String name, String org, long cost, int baseSlots, String icon,
                               Capacity capacity, List<Extension> extensions, boolean active) {

        /** Gibt es dieses Fahrzeug oder diese Ausrüstung hier mit den gebauten Erweiterungen? */
        public boolean offers(String key, Collection<String> built) {
            List<Extension> needed = unlocking(key);
            return needed.isEmpty() || needed.stream().anyMatch(e -> built.contains(e.key()));
        }

        /**
         * Abrollbehälter stehen immer auf eigenen Plätzen, Anhänger nur in Gebäuden, die welche dafür haben. Sonst
         * stehen sie bei ihrem Zugfahrzeug.
         */
        public boolean needsBay(EquipmentType type) {
            return type.kind() == EquipmentKind.CONTAINER || type.kind() == EquipmentKind.TRAILER
                    && extensions.stream().flatMap(e -> e.bays().stream()).anyMatch(b -> b.types().contains(type.key()));
        }

        /** Können hier Hubschrauber landen? */
        public boolean landing(Collection<String> built) {
            return capacity.helipad() || extensions.stream().anyMatch(e -> e.helipad() && built.contains(e.key()));
        }

        /** Erweiterungen, von denen es für dieses Fahrzeug oder diese Ausrüstung mindestens eine braucht. */
        public List<Extension> unlocking(String key) {
            return extensions.stream().filter(e -> e.unlocks().contains(key)).toList();
        }
    }

    /**
     * Ausstattung eines Gebäudes.
     *
     * @param personnel  Höchstzahl an Personal
     * @param staff      Grundpersonal, im Baupreis enthalten
     * @param classrooms gleichzeitige Lehrgänge
     * @param seats      Teilnehmer je Lehrgang
     * @param owner      wer es bauen darf: PLAYER (Vorgabe), ALLIANCE oder BOTH
     * @param minBuildings so viele eigene Gebäude braucht ein Spieler vorher
     * @param terrain    Gelände, das in der Nähe liegen muss (WATER, MOUNTAIN, COAST), {@code null} = überall
     * @param volunteerOption der Spieler wählt zwischen ehrenamtlicher und hauptamtlicher Besetzung
     * @param freeStaff  Hauptamtliche kosten hier kein Gehalt
     * @param startAreas Fachbereiche, von denen der Spieler beim Bau einen wählt, leer = keine Auswahl
     * @param buildMinutes Bauzeit eines neuen Gebäudes
     * @param levels     Ausbaustufen, {@code null} = nicht ausbaubar
     * @param maxPerPlayer so viele darf ein Spieler davon haben, 0 = beliebig viele
     * @param controlCenter Leitstelle, in der Disponenten arbeiten
     * @param bonus      Aufschlag in Prozent auf die Vergütung für Patienten der Fachabteilungen in {@code departments}
     * @param needs      Schlüssel eines Gebäudetyps, von dem der Spieler vorher eines fertig haben muss, {@code null} = keines
     * @param clinic     Bereiche für den Klinikbetrieb, {@code null} = keine
     * @param firstStation darf trotz {@code minBuildings} das allererste Gebäude eines Spielers sein
     * @param firstCost  Baukosten als allererstes Gebäude, {@code null} = der übliche Preis
     * @param startEquipment Schlüssel der Ausrüstung, die mit dem ersten Fahrzeug des allerersten Gebäudes mitgekauft wird
     * @param helipad    Hubschrauber mit Patienten können hier von Anfang an landen
     */
    public record Capacity(int beds, int cells, List<String> departments, int personnel, List<Staff> staff,
                           int classrooms, int seats, String owner, int minBuildings, String terrain,
                           boolean volunteerOption, boolean freeStaff, List<StartArea> startAreas, int buildMinutes, Levels levels,
                           int bonus, int maxPerPlayer, boolean controlCenter, String needs, Clinic clinic,
                           boolean firstStation, Long firstCost, List<String> startEquipment, boolean helipad) {
        public Capacity {
            startEquipment = startEquipment == null ? List.of() : startEquipment;
            owner = owner == null ? "PLAYER" : owner;
            departments = departments == null ? List.of() : departments;
            staff = staff == null ? List.of() : staff;
            startAreas = startAreas == null ? List.of() : startAreas;
        }

        public boolean buildableBy(boolean alliance) {
            return "BOTH".equals(owner) || (alliance ? "ALLIANCE" : "PLAYER").equals(owner);
        }

        /**
         * So viele fertige Gebäude braucht ein Spieler vorher.
         *
         * @param first er hat noch gar kein Gebäude
         */
        public int buildingsNeeded(boolean first) {
            return first && firstStation ? 0 : minBuildings;
        }
    }

    /**
     * Fachbereich, mit dem eine Wache beginnt.
     *
     * @param extension Erweiterung, die im ersten Gebäude dieser Art damit schon gebaut ist, {@code null} = keine
     * @param vehicles  Schlüssel der Fahrzeuge, von denen eines gleich mitgekauft wird
     */
    public record StartArea(String key, String name, String text, String extension, List<String> vehicles) {
        public StartArea {
            vehicles = vehicles == null ? List.of() : vehicles;
        }
    }

    /**
     * Ausbaustufen einer Wache. Jede bringt einen Stellplatz. Stufe n kostet n-mal so viel und dauert n-mal so lange
     * wie die erste.
     *
     * @param personnel zusätzliche Personalplätze je Stufe
     */
    public record Levels(int max, long cost, int minutes, int personnel) {
    }

    public record Staff(int count, List<String> trainings) {
        public Staff {
            trainings = trainings == null ? List.of() : trainings;
        }
    }

    /** Lehrgang, der in Gebäuden des Typs {@code school} und der Typen {@code alsoAt} stattfindet. {@code cost} gilt je Teilnehmer. */
    /** @param requires Ausbildungen, die eine Person vorher braucht */
    public record Training(long id, String key, String name, String org, int durationMinutes, long cost,
                           String school, List<String> alsoAt, String description, List<String> requires, boolean active) {

        public boolean isTaughtAt(String buildingType) {
            return school.equals(buildingType) || alsoAt.contains(buildingType);
        }
    }

    /** So viele Personen der Besatzung müssen diese Ausbildung haben. */
    public record TrainingNeed(String key, int count) {
    }

    /**
     * Einmalig kaufbare Erweiterung eines Gebäudes.
     *
     * @param minutes  Bauzeit
     * @param requires Schlüssel der Erweiterungen, die vorher fertig sein müssen
     * @param minBeds  so viele Betten müssen vorher da sein
     * @param bonus    Aufschlag in Prozent auf die Vergütung für Patienten ihrer Fachabteilungen
     * @param perBuildings nur in jedem so vielten fertigen Gebäude dieses Typs möglich, 0 = in jedem
     * @param unlocks  Schlüssel der Fahrzeuge und Ausrüstung, die es in diesem Gebäude erst mit der Erweiterung gibt
     * @param bays     zusätzliche Plätze nur für bestimmte Fahrzeuge und Ausrüstung
     * @param storage  Lagerplätze für Rollcontainer
     * @param countsAs Schlüssel eines Gebäudetyps: Für dessen Einsätze zählt dieses Gebäude mit
     * @param specialization Schlüssel der Erweiterung, auf deren Einsätze sich die Wache damit beschränken kann
     * @param staff    so viele Personen fangen an, sobald die Erweiterung fertig ist
     * @param trained  so viele Leute der Wache haben dann mindestens diese Ausbildung
     * @param teaches  Schlüssel eines Gebäudetyps: Die Schule bietet damit auch dessen Lehrgänge an
     * @param controlCenter Leitstelle in der Wache, mit allem, was auch ein eigenes Leitstellengebäude kann
     * @param extraRadius um so viele Meter liegen die Einsätze der Wache weiter weg
     * @param extraMissions so viele Einsätze mehr kann die Wache zugleich haben
     * @param flexible ihre Stellplätze nehmen auch Anhänger und Abrollbehälter auf
     * @param refitPlaces so viele Fahrzeuge lassen sich hier zugleich umrüsten, siehe {@link Refit}
     * @param care     Pflege, von der alle Feuerwehreinsätze in der Umgebung etwas haben
     * @param clinic   was sie zum Klinikbetrieb beiträgt, {@code null} = nichts
     * @param control  womit sie eine Leitstelle besser ausstattet, {@code null} = nichts
     * @param series   Erweiterungen mit demselben Namen stehen im Ausbau als ein Block mit Stufen, {@code null} = einzeln
     * @param atBuild  Art der Wache, z. B. Werkfeuerwehr: nur beim Bau des Gebäudes wählbar, nicht im Ausbau
     * @param helipad  Landeplatz: Erst damit können Hubschrauber Patienten herbringen
     */
    public record Extension(String key, String name, long cost, int slots, int beds, int cells,
                            List<String> departments, int personnel, int classrooms, int minutes, List<String> requires,
                            int minBeds, int bonus, int perBuildings, List<String> unlocks,
                            List<Bay> bays, int storage, String countsAs, String specialization, int staff, List<TrainingNeed> trained, String teaches,
                            boolean controlCenter, int extraRadius, int extraMissions, boolean flexible, int refitPlaces, Care care,
                            Clinic clinic, Control control, String series, boolean atBuild, boolean helipad) {
        public Extension {
            requires = requires == null ? List.of() : requires;
            departments = departments == null ? List.of() : departments;
            unlocks = unlocks == null ? List.of() : unlocks;
            bays = bays == null ? List.of() : bays;
            trained = trained == null ? List.of() : trained;
        }

        /** Bringt sie Platz für Fahrzeuge? Den gibt es nur in eigenen Gebäuden, der Verbund hat keine Fahrzeuge. */
        public boolean station() {
            return slots > 0 || !bays.isEmpty() || countsAs != null;
        }
    }

    /**
     * Ausstattung einer Leitstelle durch eine Erweiterung. Mehrere zählen zusammen.
     *
     * @param desks    zusätzliche Arbeitsplätze
     * @param perDay   zusätzliche Einsätze je Disponent und Tag
     * @param speed    um so viel Prozent kürzer ist die Pause zwischen zwei Einsätzen
     * @param credits  so viele Prozentpunkte mehr von den Credits
     * @param training um so viel Prozent kürzer sind Ausbildung und Fachlehrgänge
     * @param turnout  um so viel Prozent schneller rücken hauptamtliche Wachen dieser Leitstelle aus
     * @param courses  hier gibt es Fachlehrgänge
     */
    public record Control(int desks, int perDay, int speed, int credits, int training, int turnout, boolean courses) {

        public static final Control NONE = new Control(0, 0, 0, 0, 0, 0, false);
        /** Mehr als das kürzt keine Ausstattung, auch wenn das Team höhere Werte einträgt. */
        private static final int MOST = 90;

        public Control plus(Control o) {
            return new Control(desks + o.desks, perDay + o.perDay, Math.min(MOST, speed + o.speed), Math.min(100, credits + o.credits),
                    Math.min(MOST, training + o.training), Math.min(MOST, turnout + o.turnout), courses || o.courses);
        }
    }

    /**
     * Beitrag eines Gebäudes oder einer Erweiterung zum Klinikbetrieb.
     *
     * @param stations   Plätze je Bereich
     * @param ambulances eigene Krankenwagen für Verlegungen
     * @param speed      um so viel Prozent geht jede Behandlung schneller
     * @param walkIns    um so viel Prozent kommen mehr Patienten von selbst
     * @param income     um so viel Prozent bringen Patienten, die von selbst kommen, und Rehabilitanden mehr Credits
     */
    public record Clinic(Map<Station, Integer> stations, int ambulances, int speed, int walkIns, int income) {
        public Clinic {
            stations = stations == null ? Map.of() : stations;
        }
    }

    /** Bereiche einer Klinik. Auf der Normalstation (WARD) ist immer Platz, sie hat keine eigene Zahl. */
    public enum Station {
        EMERGENCY("Notaufnahme"), SHOCK("Schockraum"), IMAGING("Bildgebung"), THEATRE("Operationssaal"), CATH("Herzkatheterlabor"),
        INTENSIVE("Intensivstation"), STROKE("Stroke Unit"), DELIVERY("Kreißsaal"),
        THERAPY("Therapieraum"), ENDOSCOPY("Endoskopie"), DIALYSIS("Dialyse"), INFUSION("Infusionsambulanz"), BURN("Verbrennungseinheit"),
        ISOLATION("Isolierzimmer"), REHAB("Rehabilitation"), WARD("Normalstation");

        private final String label;

        Station(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** HOSES = gepflegte Schläuche, die Arbeit geht schneller. BREATHING = gewartete Atemschutzgeräte, es gibt mehr Credits. */
    public enum Care { HOSES, BREATHING }

    /** Was sich an einem Fahrzeug der Feuerwehr verbessern lässt. */
    public enum Refit {
        TANK("water", "Löschwassertank"), PUMP("pump", "Pumpenleistung"), LOAD("load", "Ladefläche"), SPEED(null, "Tempo");

        private final String capability;
        private final String label;

        Refit(String capability, String label) {
            this.capability = capability;
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** Name dieser Umrüstung in Einstellungen und Fähigkeiten, zum Beispiel {@code Tank}. */
        public String suffix() {
            return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
        }

        /** Der Wert ohne Umrüstung, beim Tempo in Prozent. 0: Das hat dieses Fahrzeug nicht. */
        public long value(VehicleType type) {
            return capability == null ? Math.round(type.speedFactor * 100) : type.capabilities.path(capability).asLong();
        }
    }

    /** Ein Fahrzeug, wie es der Spieler zusammengestellt hat. */
    public interface Fitted {
        long typeId();

        boolean drone();

        /** So viel Prozent mehr je Umrüstung, nur vorhandene. */
        Map<Refit, Integer> refits();

        /** Steht sein Behandlungsplatz? Dann versorgt es dort so viele Patienten, wie er Plätze hat. */
        default boolean post() {
            return false;
        }
    }

    /** {@code count} Plätze, auf denen nur diese Fahrzeuge und Ausrüstung stehen dürfen. */
    public record Bay(int count, List<String> types) {
    }

    /** TRAILER = Anhänger, CONTAINER = Abrollbehälter, MODULE = Rollcontainer. */
    public enum EquipmentKind { TRAILER, CONTAINER, MODULE }

    /**
     * Ausrüstung, die ein Fahrzeug mitnimmt. Solange sie verladen ist, ergänzt sie dessen Eigenschaften.
     *
     * @param size     Lagerplätze und Ladefläche, nur bei Rollcontainern
     * @param carriers Schlüssel der Fahrzeuge, bei Rollcontainern auch der Abrollbehälter, die sie mitnehmen
     * @param minCrew  so viele Leute braucht das Fahrzeug, um sie einzusetzen
     * @param requiredTrainings ohne diese Ausbildungen in der Besatzung bringt sie nur, was in {@code untrainedRoles} steht
     */
    public record EquipmentType(long id, String key, String name, String shortName, EquipmentKind kind, long cost,
                                int size, List<String> carriers, JsonNode capabilities, int minCrew,
                                List<TrainingNeed> requiredTrainings, List<String> allowedBuildings, boolean active) {
        /** Schlüssel des Fahrzeugs, das auf diesem Anhänger zum Einsatz kommt, sonst {@code null}. */
        public String carries() {
            return kind == EquipmentKind.TRAILER ? capabilities.path("carries").asText(null) : null;
        }

        public boolean usableBy(int crew, Map<String, Integer> trainings) {
            return crew >= minCrew && requiredTrainings.stream()
                    .allMatch(n -> trainings.getOrDefault(n.key(), 0) >= n.count());
        }
    }

    /**
     * Personen am Einsatzort: mit {@code probability} zwischen {@code min} und {@code max}.
     *
     * @param role Funktion des Fahrzeugs, das sie versorgt, {@code null} = RTW oder Funkstreifenwagen
     */
    public record PersonGroup(int min, int max, double probability, String role, List<String> departments,
                              double doctorProbability, double transportProbability, int treatmentSeconds) {
        public static final PersonGroup NONE = new PersonGroup(0, 0, 0, null, null, 0, 0, 0);

        public PersonGroup {
            departments = departments == null ? List.of() : departments;
        }

        /** Ohne diese Personen ergibt der Einsatz keinen Sinn. */
        public boolean certain() {
            return min > 0 && probability >= 1;
        }

        public String roleOr(String fallback) {
            return role == null ? fallback : role;
        }
    }

    public record VehicleRole(String key, String label, String labelPlural) {
        public String labelFor(long count) {
            return count == 1 ? label : labelPlural;
        }
    }

    public record VehicleType(long id, String key, String name, String shortName, String org, int minCrew,
                              int maxCrew, String radioCode, JsonNode capabilities, double speedFactor, long cost,
                              List<String> allowedBuildings, String icon, List<TrainingNeed> requiredTrainings,
                              boolean active) {
        /**
         * Darf das Fahrzeug ausrücken? Auch unterbesetzt, nur Fachkräfte wie der Notarzt müssen dabei sein.
         * {@code trainings}: wie viele Personen welche Ausbildung haben.
         */
        public boolean canRespond(int crew, Map<String, Integer> trainings) {
            return crew > 0 && requiredTrainings.stream()
                    .allMatch(n -> trainings.getOrDefault(n.key(), 0) >= n.count());
        }

        /** In der Fahrzeugwerkstatt lassen sich nur Fahrzeuge der Feuerwehr umbauen. */
        public boolean isRefittable() {
            return org.equals("fire") && !isAirborne();
        }

        /** Luftfahrzeuge fliegen in gerader Linie mit eigener Geschwindigkeit. */
        public boolean isAirborne() {
            return capabilities.path("air").asBoolean();
        }

        /** Luftfahrzeuge, THW und Bundeswehr helfen bundesweit, alle anderen nur bis zur Grenze aus den Einstellungen. */
        public boolean isNationwide() {
            return isAirborne() || Organization.of(org).nationwide();
        }

        /** Mit Blaulicht und Horn, damit es Sonderrechte nutzen kann. */
        public boolean hasLights() {
            return !capabilities.path("noLights").asBoolean();
        }

        /** Größenklasse für das Höchsttempo, wie in {@code lib/speed.ts}. */
        public String size() {
            return switch (icon) {
                case "car" -> "car";
                case "bus", "command", "ambulance" -> "van";
                case "ladder", "crane", "swap" -> "heavy";
                default -> "truck";
            };
        }

        /** Geschwindigkeit eines Luftfahrzeugs in km/h. */
        public double airSpeed() {
            return capabilities.path("speedKmh").asDouble(DEFAULT_AIR_SPEED);
        }

        /** Muster für den Funkrufnamen, in der Regel das der Organisation. */
        public String callsignGroup() {
            return capabilities.path("callsign").asText(org);
        }

        /** Steht beim Bau einer Wache als erstes Fahrzeug zur Auswahl. */
        public boolean isStarter() {
            return capabilities.path("starter").asBoolean();
        }

        /** Beim THW wählt der Spieler zwischen E-Horn und Presslufthorn, solange der Typ keines vorgibt. */
        public boolean hornChoice() {
            return org.equals("thw") && !isAirborne() && !icon.equals("boat") && !capabilities.hasNonNull("horn");
        }

        /** So viele Patienten oder Gefangene versorgt es gleichzeitig, wenn es die nötige Funktion hat. */
        public int persons() {
            return Math.max(1, capabilities.path("persons").asInt(1));
        }

        /** So viele Patienten passen auf den Behandlungsplatz, den es an der Einsatzstelle aufbauen kann. 0: keiner. */
        public int treatmentPlaces() {
            return capabilities.path("treatmentPlaces").asInt();
        }

        /** Fährt der Spieler dieses Fahrzeug wahlweise mit oder ohne Drohne? */
        public boolean droneChoice() {
            return capabilities.path("droneSeats").asInt() > 0;
        }

        /**
         * Das Fahrzeug in dieser Zusammenstellung. {@code capabilities.droneSeats} nennt die Plätze neben der Drohne, mit ihr ist es
         * kein Mannschaftstransporter. Ohne sie braucht es keine Drohnensteuerer. Andere Typen bleiben, wie sie sind.
         */
        public VehicleType fitted(boolean drone) {
            if (!droneChoice()) {
                return this;
            }
            ObjectNode changed = capabilities.deepCopy();
            ArrayNode roles = changed.putArray("roles");
            capabilities.path("roles").forEach(r -> {
                if (!r.asText().equals(drone ? "MTF" : "DROHNE")) {
                    roles.add(r);
                }
            });
            int seats = drone ? Math.min(maxCrew, capabilities.path("droneSeats").asInt()) : maxCrew;
            return new VehicleType(id, key, name, shortName, org, Math.min(minCrew, seats), seats, radioCode, changed, speedFactor, cost,
                    allowedBuildings, icon, drone ? requiredTrainings : requiredTrainings.stream().filter(n -> !n.key().equals(DRONE)).toList(),
                    active);
        }

        /** Ladefläche für Rollcontainer. */
        public int load() {
            return capabilities.path("load").asInt();
        }

        private VehicleType with(JsonNode changed) {
            return new VehicleType(id, key, name, shortName, org, minCrew, maxCrew, radioCode, changed, speedFactor,
                    cost, allowedBuildings, icon, requiredTrainings, active);
        }

        public boolean hasRole(String role) {
            return StreamSupport.stream(capabilities.path("roles").spliterator(), false)
                    .anyMatch(r -> r.asText().equals(role));
        }

        /**
         * Grundfahrzeug seiner Organisation: Damit lassen sich allein schon Einsätze abschließen. Fachkräfte, die ein
         * erstes Fahrzeug braucht, bringt das Grundpersonal mit.
         */
        public boolean isBasic() {
            return isStarter() || requiredTrainings.isEmpty() && BASIC_ROLES.containsKey(org) && hasRole(BASIC_ROLES.get(org));
        }
    }

    /** Ausbildung zum Zugführer, führt von einem Einsatzleitwagen aus. */
    public static final String PLATOON_LEADER = "zugfuehrer";
    /** Ausbildung zum Drohnensteuerer. */
    private static final String DRONE = "drohne";
    /** Ausbildung zum Atemschutzgeräteträger. */
    public static final String BREATHING_APPARATUS = "agt";

    /** Funktion des Grundfahrzeugs je Organisation, mit der ein Spieler anfangen kann. Die übrigen kommen später dazu. */
    public static final Map<String, String> BASIC_ROLES = Map.of("fire", "LF", "ems", "RTW", "police", "FUSTW",
            "thw", "GKW");
    private static final double DEFAULT_AIR_SPEED = 220;
    /** Zahlen, die nichts über die Leistung aussagen und sich deshalb nicht addieren. */
    private static final VehicleType NO_VEHICLE = new VehicleType(0, "", "", "", "", 0, 0, "", JsonNodeFactory.instance.objectNode(), 1, 0, List.of(), "",
            List.of(), true);
    private static final Set<String> DESCRIPTIVE = Set.of("order", "load", "persons", "droneSeats", "treatmentPlaces");
    /** Versorgt gewöhnliche Patienten. */
    public static final String AMBULANCE = "RTW";

    public record MissionTemplate(long id, String key, String keyword, String description, String org,
                                  String requirementsJson, int durationSeconds, long credits, JsonNode unlock,
                                  List<String> locationTypes, int weight, List<Escalation> escalations,
                                  List<Reinforcement> reinforcements, PersonGroup patients,
                                  PersonGroup prisoners, CallScript call, List<Weather> weather, Procedure procedure,
                                  List<Extra> extras, Site site) {

        /** An keinen festen Ort gebunden. */
        public MissionTemplate(long id, String key, String keyword, String description, String org, String requirementsJson,
                               int durationSeconds, long credits, JsonNode unlock, List<String> locationTypes, int weight,
                               List<Escalation> escalations, List<Reinforcement> reinforcements, PersonGroup patients,
                               PersonGroup prisoners, CallScript call, List<Weather> weather, Procedure procedure, List<Extra> extras) {
            this(id, key, keyword, description, org, requirementsJson, durationSeconds, credits, unlock, locationTypes, weight,
                    escalations, reinforcements, patients, prisoners, call, weather, procedure, extras, null);
        }

        /** Ohne Bezug zum Wetter, ohne besonderen Ablauf und ohne willkommene Zusatzhilfe. */
        public MissionTemplate(long id, String key, String keyword, String description, String org, String requirementsJson,
                               int durationSeconds, long credits, JsonNode unlock, List<String> locationTypes, int weight,
                               List<Escalation> escalations, List<Reinforcement> reinforcements, PersonGroup patients,
                               PersonGroup prisoners, CallScript call) {
            this(id, key, keyword, description, org, requirementsJson, durationSeconds, credits, unlock, locationTypes, weight,
                    escalations, reinforcements, patients, prisoners, call, List.of(), null, List.of());
        }

        /** Dieselbe Lage in anderem Umfang. */
        public MissionTemplate resized(String requirements, long newCredits, List<Escalation> next, List<Reinforcement> more,
                                       PersonGroup hurt, PersonGroup arrested) {
            return new MissionTemplate(id, key, keyword, description, org, requirements, durationSeconds, newCredits, unlock,
                    locationTypes, weight, next, more, hurt, arrested, call, weather, procedure, extras, site);
        }
    }

    /** Gebiet, in dem eine Großlage immer liegt, etwa ein bestimmter Wald. */
    public record Site(String name, double lat, double lon, double km) {
    }

    /** Besonderer Ablauf vor der eigentlichen Arbeit. */
    public enum Procedure {
        /** Bahnstrecke sperren. */
        CLOSURE,
        /** Jemanden suchen. */
        SEARCH,
        /** Sperrkreis, Evakuierung, Entschärfung. */
        BOMB,
        /** Ein Wagen flüchtet, die Streifen fahren hinterher. */
        CHASE,
        /** Theaterwache, Sanitätsdienst und Ähnliches: Bindet die Fahrzeuge oft für Stunden. */
        GUARD
    }

    /**
     * Meldebild: So schildert ein Anrufer die Lage. Den Ort und die Zahl der Verletzten ergänzt das Spiel.
     *
     * @param injuries {@code null}, wenn es in der Vorlage keine Patienten gibt
     * @param similar  Schlüssel leicht zu verwechselnder Vorlagen
     */
    public record CallScript(String opening, String caller, String what, String count, String injuries,
                             List<String> similar) {
        public CallScript {
            similar = similar == null ? List.of() : similar;
        }
    }

    /** Mit {@code probability} wird der Einsatz nach rund {@code afterSeconds} zur Vorlage {@code template}. */
    public record Escalation(String template, double probability, int afterSeconds) {
    }

    /** Mit {@code probability} kommen während der Abarbeitung Anforderungen dazu, {@code credits} ist der Zuschlag. */
    public record Reinforcement(double probability, String text, JsonNode requirements, long credits) {
    }

    private record Data(Map<Long, BuildingType> buildings, Map<Long, VehicleType> vehicles,
                        Map<String, VehicleRole> roles, List<MissionTemplate> missions,
                        List<MissionTemplate> majors, List<MissionTemplate> seasonal, Map<String, String> seasons,
                        Map<Long, Training> trainings, Map<Long, EquipmentType> equipment) {
    }

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };
    private static final TypeReference<List<Extension>> EXTENSIONS = new TypeReference<>() {
    };
    private static final TypeReference<List<TrainingNeed>> NEEDS = new TypeReference<>() {
    };
    private static final TypeReference<List<Escalation>> ESCALATIONS = new TypeReference<>() {
    };
    private static final TypeReference<List<Weather>> WEATHER = new TypeReference<>() {
    };
    private static final TypeReference<List<Extra>> EXTRAS = new TypeReference<>() {
    };
    private static final TypeReference<List<Reinforcement>> REINFORCEMENTS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private volatile Data data;

    public Catalog(JdbcClient db, Json json, GameSettings settings) {
        this.db = db;
        this.json = json;
        this.settings = settings;
    }

    /** Ändert sich mit jedem Laden. Daran erkennt man, ob daraus Abgeleitetes noch gilt. */
    Object snapshot() {
        return data;
    }

    /** Nach Änderungen an Inhalten aufrufen und wenn eine Organisation an- oder abgeschaltet wird. */
    public synchronized void reload() {
        // Was zu einer abgeschalteten Organisation gehört, gilt als nicht aktiv. Vorhandenes bleibt stehen.
        Set<String> closed = Set.copyOf(db.sql("SELECT substr(key, length(:prefix) + 1) FROM game_settings "
                        + "WHERE key LIKE :prefix || '%' AND value_json = 'false'::jsonb")
                .param("prefix", Organization.SETTING).query(String.class).list());
        var buildings = db.sql("SELECT * FROM building_types ORDER BY id").query((rs, i) -> new BuildingType(
                rs.getLong("id"), rs.getString("key"), rs.getString("name"), rs.getString("org"),
                rs.getLong("base_cost"), rs.getInt("base_slots"), rs.getString("icon"),
                json.read(rs.getString("properties_json"), Capacity.class),
                json.read(rs.getString("extensions_json"), EXTENSIONS), rs.getBoolean("active") && !closed.contains(rs.getString("org")))).list();
        var trainings = db.sql("SELECT * FROM trainings ORDER BY id").query((rs, i) -> new Training(
                rs.getLong("id"), rs.getString("key"), rs.getString("name"), rs.getString("org"),
                rs.getInt("duration_minutes"), rs.getLong("cost"), rs.getString("school"), json.read(rs.getString("also_at_json"), STRINGS),
                rs.getString("description"), json.read(rs.getString("requires_json"), STRINGS),
                rs.getBoolean("active") && !closed.contains(rs.getString("org")))).list();
        Set<String> closedBuildings = buildings.stream().filter(b -> closed.contains(b.org())).map(BuildingType::key).collect(Collectors.toSet());
        var equipment = db.sql("SELECT * FROM equipment_types ORDER BY id").query((rs, i) -> new EquipmentType(
                rs.getLong("id"), rs.getString("key"), rs.getString("name"), rs.getString("short_name"),
                EquipmentKind.valueOf(rs.getString("kind")), rs.getLong("cost"), rs.getInt("size"),
                json.read(rs.getString("carriers_json"), STRINGS),
                json.read(rs.getString("capabilities_json"), JsonNode.class), rs.getInt("min_crew"),
                json.read(rs.getString("required_trainings_json"), NEEDS),
                json.read(rs.getString("allowed_building_types_json"), STRINGS), rs.getBoolean("active")
                && !closedBuildings.containsAll(json.read(rs.getString("allowed_building_types_json"), STRINGS)))).list();
        // Was auf einem Tieflader zum Einsatz kommt, gibt es nur noch mit ihm zu kaufen.
        Set<String> carried = equipment.stream().filter(EquipmentType::active).map(EquipmentType::carries).filter(Objects::nonNull).collect(Collectors.toSet());
        var vehicles = db.sql("SELECT * FROM vehicle_types ORDER BY id").query((rs, i) -> new VehicleType(
                rs.getLong("id"), rs.getString("key"), rs.getString("name"), rs.getString("short_name"),
                rs.getString("org"), rs.getInt("min_crew"), rs.getInt("max_crew"), rs.getString("radio_code"),
                json.read(rs.getString("capabilities_json"), JsonNode.class), rs.getDouble("speed_factor"),
                rs.getLong("cost"), json.read(rs.getString("allowed_building_types_json"), STRINGS),
                rs.getString("icon"), list(rs.getString("required_trainings_json"), NEEDS),
                rs.getBoolean("active") && !closed.contains(rs.getString("org")) && !carried.contains(rs.getString("key")))).list();
        var roles = db.sql("SELECT * FROM vehicle_roles").query((rs, i) -> new VehicleRole(
                rs.getString("key"), rs.getString("label"), rs.getString("label_plural"))).list();
        Map<String, String> seasons = new HashMap<>();
        db.sql("SELECT key, season FROM mission_templates WHERE season IS NOT NULL").query(rs -> {
            seasons.put(rs.getString(1), rs.getString(2));
        });
        var missions = templates("season IS NULL AND NOT major", closed);
        data = new Data(byKey(buildings, BuildingType::id), byKey(vehicles, VehicleType::id),
                byKey(roles, VehicleRole::key), missions, templates("season IS NULL AND major", closed),
                templates("season IS NOT NULL AND NOT major", closed), seasons, byKey(trainings, Training::id),
                byKey(equipment, EquipmentType::id));
    }

    private List<MissionTemplate> templates(String condition, Set<String> closed) {
        return db.sql("SELECT * FROM mission_templates WHERE active AND " + condition + " ORDER BY id")
                .query((rs, i) -> new MissionTemplate(rs.getLong("id"), rs.getString("key"), rs.getString("keyword"),
                        rs.getString("description"), rs.getString("org"), rs.getString("requirements_json"),
                        rs.getInt("duration_seconds"), rs.getLong("credits"),
                        json.read(rs.getString("unlock_json"), JsonNode.class),
                        json.read(rs.getString("location_types_json"), STRINGS), rs.getInt("weight"),
                        list(rs.getString("escalations_json"), ESCALATIONS),
                        list(rs.getString("reinforcements_json"), REINFORCEMENTS), persons(rs.getString("patients_json")),
                        persons(rs.getString("prisoners_json")), call(rs.getString("call_json")),
                        list(rs.getString("weather_json"), WEATHER), procedure(rs.getString("procedure_json")),
                        list(rs.getString("extras_json"), EXTRAS), rs.getString("site_json") == null ? null : json.read(rs.getString("site_json"), Site.class))).list().stream()
                .filter(t -> !closed.contains(t.org())).toList();
    }

    /** Frei definierter Einsatz im Format der Vorlagen. Er hat keine Nummer (0). */
    public MissionTemplate parseTemplate(JsonNode n) {
        return new MissionTemplate(0, n.path("key").asText("frei"), n.path("keyword").asText(),
                n.path("description").asText(), n.path("org").asText(), n.path("requirements").toString(),
                n.path("durationSeconds").asInt(), n.path("credits").asLong(), n.path("unlock"), List.of("ROAD"), 0,
                list(n.has("escalations") ? n.get("escalations").toString() : null, ESCALATIONS),
                list(n.has("reinforcements") ? n.get("reinforcements").toString() : null, REINFORCEMENTS),
                persons(n.has("patients") ? n.get("patients").toString() : null),
                persons(n.has("prisoners") ? n.get("prisoners").toString() : null),
                call(n.has("call") ? n.get("call").toString() : null), List.of(),
                procedure(n.has("procedure") ? n.get("procedure").toString() : null),
                list(n.has("extras") ? n.get("extras").toString() : null, EXTRAS));
    }

    /** Wie {@link #parseTemplate}, mit den Angaben, wo, wie oft und bei welchem Wetter der Einsatz entsteht. */
    public MissionTemplate parsePlayerTemplate(JsonNode n) {
        MissionTemplate t = parseTemplate(n);
        return new MissionTemplate(0, t.key, t.keyword, t.description, t.org, t.requirementsJson, t.durationSeconds, t.credits, t.unlock,
                json.read(n.path("locationTypes").toString(), STRINGS), n.path("weight").asInt(), t.escalations, t.reinforcements, t.patients,
                t.prisoners, t.call, list(n.has("weather") ? n.get("weather").toString() : null, WEATHER), t.procedure, t.extras);
    }

    private Procedure procedure(String text) {
        return text == null ? null : json.read(text, Procedure.class);
    }

    private CallScript call(String text) {
        return text == null ? null : json.read(text, CallScript.class);
    }

    private PersonGroup persons(String text) {
        return text == null ? PersonGroup.NONE : json.read(text, PersonGroup.class);
    }

    private <T> List<T> list(String text, TypeReference<List<T>> type) {
        return text == null ? List.of() : json.read(text, type);
    }

    private static <K, T> Map<K, T> byKey(List<T> list, Function<T, K> key) {
        return list.stream().collect(Collectors.toMap(key, Function.identity(), (a, b) -> a,
                LinkedHashMap::new));
    }

    private Data data() {
        if (data == null) {
            // Unter der Sperre noch einmal nachsehen: Beim Start lädt der SeedLoader in einer offenen Transaktion. Wer hier auf ihn
            // gewartet hat und dann selbst lädt, sähe dessen Inhalte noch nicht und überschriebe sie mit dem alten Stand.
            synchronized (this) {
                if (data == null) {
                    reload();
                }
            }
        }
        return data;
    }

    public List<BuildingType> buildingTypes() {
        return List.copyOf(data().buildings.values());
    }

    public List<VehicleType> vehicleTypes() {
        return List.copyOf(data().vehicles.values());
    }

    public List<VehicleRole> roles() {
        return List.copyOf(data().roles.values());
    }

    public List<Training> trainings() {
        return List.copyOf(data().trainings.values());
    }

    public Training training(long id) {
        return data().trainings.get(id);
    }

    public String trainingName(String key) {
        return data().trainings.values().stream().filter(t -> t.key().equals(key)).map(Training::name).findFirst()
                .orElse(key);
    }

    /** Vorlagen, aus denen der Generator wählt. Großlagen gehören nicht dazu. */
    public List<MissionTemplate> missionTemplates() {
        return data().missions;
    }

    /** Vorlagen aller Saisons. Sie kommen nur vor, während ein Event sie nennt oder ein Feiertag läuft, der so heißt wie ihre Saison. */
    public List<MissionTemplate> seasonalTemplates() {
        return data().seasonal;
    }

    /** Vorlagen dieser Saison. Groß- und Kleinschreibung sind egal, weil das Team sie von Hand einträgt. */
    public List<MissionTemplate> seasonalTemplates(String season) {
        return data().seasonal.stream().filter(t -> season.equalsIgnoreCase(season(t.key()))).toList();
    }

    /** Saison einer Vorlage, sonst {@code null}. */
    public String season(String key) {
        return data().seasons.get(key);
    }

    /** Großlagen, die ein Verbund starten kann. */
    public List<MissionTemplate> majorTemplates() {
        return data().majors;
    }

    public Optional<MissionTemplate> missionTemplate(String key) {
        return data().missions.stream().filter(t -> t.key().equals(key)).findFirst();
    }

    public BuildingType buildingType(long id) {
        return data().buildings.get(id);
    }

    public VehicleType vehicleType(long id) {
        return data().vehicles.get(id);
    }

    /** Mit der Wahl des Spielers, siehe {@link VehicleType#fitted}. */
    public VehicleType vehicleType(long id, boolean drone) {
        return vehicleType(id).fitted(drone);
    }

    /** Das Fahrzeug mit der Wahl des Spielers und allen Umrüstungen. */
    public VehicleType typeOf(Fitted vehicle) {
        VehicleType type = vehicleType(vehicle.typeId(), vehicle.drone());
        if (vehicle.refits().isEmpty() && !vehicle.post()) {
            return type;
        }
        ObjectNode changed = type.capabilities.deepCopy();
        double speed = type.speedFactor;
        for (Map.Entry<Refit, Integer> refit : vehicle.refits().entrySet()) {
            if (refit.getKey() == Refit.SPEED) {
                speed *= 1 + refit.getValue() / 100.0;
                // Auch das Höchsttempo steigt, siehe Journeys.topSpeed.
                changed.put("tuned", refit.getValue());
            } else if (refit.getKey().value(type) > 0) {
                changed.put(refit.getKey().capability, improved(type, refit.getKey(), refit.getValue()));
            }
        }
        if (vehicle.post() && type.treatmentPlaces() > 0) {
            changed.put("persons", type.treatmentPlaces());
            if (!type.hasRole(AMBULANCE)) {
                changed.withArray("roles").add(AMBULANCE);
            }
        }
        return new VehicleType(type.id, type.key, type.name, type.shortName, type.org, type.minCrew, type.maxCrew, type.radioCode, changed, speed, type.cost,
                type.allowedBuildings, type.icon, type.requiredTrainings, type.active);
    }

    /** Der Wert mit so viel Prozent mehr, beim Tempo selbst in Prozent. */
    public static long improved(VehicleType type, Refit refit, int percent) {
        return Math.round(refit.value(type) * (1 + percent / 100.0));
    }

    /** So viel Prozent mehr sind bei diesem Fahrzeugtyp höchstens möglich. 0: gar nichts. */
    public int mostRefit(VehicleType type, Refit refit) {
        return refit.value(type) == 0 ? 0 : type.capabilities.path("refit" + refit.suffix()).asInt((int) settings.getLong("refit.max" + refit.suffix()));
    }

    public List<EquipmentType> equipmentTypes() {
        return List.copyOf(data().equipment.values());
    }

    /** Anhänger, auf dem dieses Fahrzeug gezogen wird, statt selbst zu fahren. */
    public Optional<EquipmentType> trailerFor(String vehicleKey) {
        return equipmentTypes().stream().filter(t -> t.active() && vehicleKey.equals(t.carries())).findFirst();
    }

    public EquipmentType equipmentType(long id) {
        return data().equipment.get(id);
    }

    /**
     * Fahrzeugtyp samt der Ausrüstung, die dieses Fahrzeug dabei hat und die seine Besatzung bedienen kann: Funktionen
     * kommen dazu, Wasser und Pumpenleistung werden zusammengezählt. Fehlt nur die Ausbildung, bleiben die einfachen
     * Funktionen, etwa läuft eine NEA 200 dann wie jede andere Netzersatzanlage.
     */
    public VehicleType equipped(Fitted vehicle, List<Long> equipment, int crew, Map<String, Integer> trainings) {
        VehicleType type = typeOf(vehicle);
        List<EquipmentType> usable = equipment.stream().map(this::equipmentType)
                .filter(e -> e.usableBy(crew, trainings)).toList();
        Set<String> simple = equipment.stream().map(this::equipmentType).filter(e -> !usable.contains(e) && crew >= e.minCrew())
                .flatMap(e -> StreamSupport.stream(e.capabilities().path("untrainedRoles").spliterator(), false)).map(JsonNode::asText)
                .filter(r -> !type.hasRole(r)).collect(Collectors.toCollection(LinkedHashSet::new));
        if (usable.isEmpty() && simple.isEmpty()) {
            return type;
        }
        VehicleType result = merge(type, usable);
        simple.stream().filter(r -> !result.hasRole(r)).forEach(((ObjectNode) result.capabilities()).withArray("roles")::add);
        return result;
    }

    /** Ausrüstung, die ohne Fahrzeug an der Einsatzstelle steht. */
    public VehicleType standalone(List<Long> equipment) {
        return merge(NO_VEHICLE, equipment.stream().map(this::equipmentType).toList());
    }

    private static VehicleType merge(VehicleType type, List<EquipmentType> equipment) {
        ObjectNode result = type.capabilities().deepCopy();
        Set<String> roles = new LinkedHashSet<>();
        result.path("roles").forEach(r -> roles.add(r.asText()));
        for (EquipmentType e : equipment) {
            e.capabilities().fields().forEachRemaining(f -> {
                if (f.getKey().equals("roles")) {
                    f.getValue().forEach(r -> roles.add(r.asText()));
                } else if (f.getValue().isNumber() && !DESCRIPTIVE.contains(f.getKey())) {
                    result.put(f.getKey(), result.path(f.getKey()).asLong() + f.getValue().asLong());
                }
            });
        }
        ArrayNode all = result.putArray("roles");
        roles.forEach(all::add);
        return type.with(result);
    }

    /** Pflichtausbildungen eines Fahrzeugs samt denen für die verladene Ausrüstung, je Lehrgang die höchste Zahl. */
    public List<TrainingNeed> trainingNeeds(long typeId, boolean drone, List<Long> equipment) {
        Map<String, Integer> result = new LinkedHashMap<>();
        Stream.concat(vehicleType(typeId, drone).requiredTrainings().stream(),
                        equipment.stream().flatMap(id -> equipmentType(id).requiredTrainings().stream()))
                .forEach(n -> result.merge(n.key(), n.count(), Math::max));
        return result.entrySet().stream().map(e -> new TrainingNeed(e.getKey(), e.getValue())).toList();
    }

    /**
     * Kann Personal dieses Gebäudes den Lehrgang brauchen? Neben denen der eigenen Organisation sind das die für
     * Fahrzeuge, die dort stehen dürfen, etwa ein NEF auf einer Feuerwache. Dazu kommt alles, was dafür Voraussetzung ist.
     */
    public boolean isUseful(Training training, BuildingType building) {
        return needed(training, building) || data().trainings.values().stream()
                .anyMatch(t -> t.requires().contains(training.key()) && isUseful(t, building));
    }

    private boolean needed(Training training, BuildingType building) {
        return training.org().equals(building.org())
                || data().vehicles.values().stream().filter(v -> v.allowedBuildings().contains(building.key()))
                .anyMatch(v -> v.requiredTrainings().stream().anyMatch(n -> n.key().equals(training.key())))
                || data().equipment.values().stream().filter(e -> e.allowedBuildings().contains(building.key()))
                .anyMatch(e -> e.requiredTrainings().stream().anyMatch(n -> n.key().equals(training.key())));
    }

    public VehicleRole role(String key) {
        return data().roles.getOrDefault(key, new VehicleRole(key, key, key));
    }
}
