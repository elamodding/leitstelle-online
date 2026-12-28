package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.ContentService;
import de.leitstellelive.content.ContentService.Change;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Einsätze, die Spieler selbst bauen. Eingereicht wird immer eine Kopie: Was der Spieler danach ändert, erreicht andere erst nach der
 * nächsten Freigabe. Mit seinem Einverständnis kann das Team den Einsatz ins Spiel für alle übernehmen.
 */
@Service
public class OwnMissions {

    /**
     * @param problem    was noch fehlt, vorher lässt er sich weder ausprobieren noch einreichen
     * @param submission PENDING oder REJECTED, {@code null} ohne
     * @param reason     Begründung einer Ablehnung
     * @param consent    darf ins Spiel für alle
     * @param asked      das Team hat um das Einverständnis gebeten
     * @param inGame     steht im Spiel für alle
     */
    public record Own(long id, JsonNode data, String problem, boolean published, int users, String submission, String reason, boolean consent,
                      boolean asked, boolean inGame, Instant updatedAt, Long credits) {
    }

    /**
     * @param users   so viele Spieler haben ihn übernommen
     * @param update  ersetzt eine schon freigegebene Fassung
     * @param consent der Verfasser ist einverstanden, dass er ins Spiel für alle kommt
     * @param credits Vergütung der freigegebenen Fassung, die er ersetzt
     * @param key     Schlüssel der Vorlage, sobald er dort steht
     * @param missing was dem Betrachter dafür noch fehlt, nur in der Galerie
     */
    public record Entry(long id, JsonNode data, long authorId, String author, int users, boolean adopted, boolean update, boolean consent,
                        String key, Instant updatedAt, List<String> missing, Long credits) {

        public String keyword() {
            return data.path("keyword").asText();
        }
    }

    /** @param trialsLeft so viele Probeläufe gehen heute noch */
    public record Overview(List<Own> missions, List<Entry> adopted, long maxOwn, long maxAdopted, long maxSeconds, long trialsLeft, boolean blocked) {
    }

    public record Named(String key, String name) {
    }

    public record Building(String key, String name, String org, List<Named> extensions) {
    }

    public record Template(String key, String keyword, String org) {
    }

    /** Alles, woraus der Baukasten auswählen lässt. */
    public record Choices(List<Building> buildings, List<Named> roles, List<Named> trainings, List<String> departments, List<Named> capabilities,
                          List<Template> templates) {
    }

    public record Reporter(String name, String reason, Instant at) {
    }

    public record ReportCase(Entry mission, List<Reporter> reporters) {
    }

    public static final int PAGE = 24;
    private static final int MAX_CHARS = 20_000;
    private static final int ASK_AGAIN_DAYS = 7;
    private static final String PREFIX = "spieler-";

    private static final String ENTRY = """
            SELECT m.*, u.name AS author, o.consent AS allowed, o.template_key AS game_key,
                (SELECT count(*) FROM own_mission_adoptions a JOIN users x ON x.id = a.user_id WHERE a.mission_id = m.id AND NOT x.social) AS users,
                EXISTS (SELECT 1 FROM own_mission_adoptions a WHERE a.mission_id = m.id AND a.user_id = :viewer) AS adopted,
                EXISTS (SELECT 1 FROM own_missions g WHERE g.origin_id = m.origin_id AND g.state = 'APPROVED' AND g.id <> m.id) AS known,
                (SELECT (g.data_json->>'credits')::bigint FROM own_missions g WHERE g.origin_id = m.origin_id AND g.state = 'APPROVED' AND g.id <> m.id) AS known_credits
            FROM own_missions m JOIN users u ON u.id = m.user_id JOIN own_missions o ON o.id = m.origin_id""";

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final Catalog catalog;
    private final ContentService content;
    private final TextFilter filter;
    private final OwnTemplates templates;
    private final Operations operations;
    private final Shortfall shortfall;
    private final InboxService inbox;
    private final ModerationNews news;
    private final EconomyService economy;

    OwnMissions(JdbcClient db, Json json, GameSettings settings, Catalog catalog, ContentService content, TextFilter filter, OwnTemplates templates,
                Operations operations, Shortfall shortfall, InboxService inbox, ModerationNews news, EconomyService economy) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.catalog = catalog;
        this.content = content;
        this.filter = filter;
        this.templates = templates;
        this.operations = operations;
        this.shortfall = shortfall;
        this.inbox = inbox;
        this.news = news;
        this.economy = economy;
    }

    private Entry entry(ResultSet rs) throws SQLException {
        return new Entry(rs.getLong("id"), json.read(rs.getString("data_json"), JsonNode.class), rs.getLong("user_id"), rs.getString("author"),
                rs.getInt("users"), rs.getBoolean("adopted"), rs.getBoolean("known"), rs.getBoolean("allowed"), rs.getString("game_key"),
                Sql.instant(rs, "updated_at"), List.of(), rs.getObject("known_credits", Long.class));
    }

    private void requireActive() {
        if (!settings.getBoolean("feature.ownMissions")) {
            throw ApiException.conflict("Eigene Einsätze sind gerade abgeschaltet.");
        }
    }

    /** Ordnet alle Änderungen eines Spielers. */
    private void lock(long userId) {
        db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Spieler gibt es nicht mehr."));
    }

    private boolean blocked(long userId) {
        return db.sql("SELECT own_missions_blocked FROM users WHERE id = :user").param("user", userId).query(Boolean.class).single();
    }

    private void begin(long userId) {
        requireActive();
        lock(userId);
        if (blocked(userId)) {
            throw ApiException.forbidden("Das Team hat das Bauen von Einsätzen für dein Konto gesperrt.");
        }
    }

    @Transactional(readOnly = true)
    public Overview overview(long userId) {
        requireActive();
        List<Own> own = db.sql("""
                        SELECT o.*, w.state AS submission, w.reason AS answer, a.id AS published, (a.data_json->>'credits')::bigint AS published_credits,
                            (SELECT count(*) FROM own_mission_adoptions x JOIN users u ON u.id = x.user_id WHERE x.mission_id = a.id AND NOT u.social) AS users
                        FROM own_missions o LEFT JOIN own_missions w ON w.origin_id = o.id AND w.state IN ('PENDING', 'REJECTED')
                            LEFT JOIN own_missions a ON a.origin_id = o.id AND a.state = 'APPROVED'
                        WHERE o.user_id = :user AND o.state = 'OWN' ORDER BY o.id DESC""").param("user", userId)
                .query((rs, i) -> new Own(rs.getLong("id"), json.read(rs.getString("data_json"), JsonNode.class), rs.getString("problem"),
                        Sql.nullableLong(rs, "published") != null, rs.getInt("users"), rs.getString("submission"), rs.getString("answer"),
                        rs.getBoolean("consent"), rs.getObject("consent_asked_at") != null, isInGame(rs.getString("template_key")), Sql.instant(rs, "updated_at"),
                        rs.getObject("published_credits", Long.class))).list();
        List<Entry> adopted = db.sql(ENTRY + " JOIN own_mission_adoptions mine ON mine.mission_id = m.id AND mine.user_id = :viewer ORDER BY mine.created_at DESC")
                .param("viewer", userId).query((rs, i) -> entry(rs)).list();
        return new Overview(own, withMissing(userId, adopted), settings.getLong("ownMissions.maxOwn"), settings.getLong("ownMissions.maxAdopted"), maxSeconds(),
                operations.trialsLeft(userId), blocked(userId));
    }

    private boolean isInGame(String key) {
        return key != null && catalog.missionTemplate(key).isPresent();
    }

    private long maxSeconds() {
        return 60 * settings.getLong("ownMissions.maxMinutes");
    }

    private List<Entry> withMissing(long userId, List<Entry> all) {
        List<Entry> entries = new ArrayList<>();
        List<MissionTemplate> readable = new ArrayList<>();
        all.forEach(e -> templates.read(e.data).ifPresent(t -> {
            entries.add(e);
            readable.add(t);
        }));
        List<List<String>> missing = shortfall.of(userId, readable);
        return IntStream.range(0, entries.size()).mapToObj(i -> {
            Entry e = entries.get(i);
            return new Entry(e.id, e.data, e.authorId, e.author, e.users, e.adopted, e.update, e.consent, isInGame(e.key) ? e.key : null, e.updatedAt, missing.get(i), e.credits);
        }).toList();
    }

    public Choices choices() {
        requireActive();
        List<BuildingType> buildings = catalog.buildingTypes().stream().filter(BuildingType::active).toList();
        return new Choices(buildings.stream().filter(b -> b.baseSlots() > 0).map(b -> new Building(b.key(), b.name(), b.org(),
                        b.extensions().stream().map(e -> new Named(e.key(), e.name())).toList())).toList(),
                catalog.roles().stream().map(r -> new Named(r.key(), r.label())).sorted(Comparator.comparing(Named::name, String.CASE_INSENSITIVE_ORDER)).toList(),
                catalog.trainings().stream().filter(Catalog.Training::active).map(t -> new Named(t.key(), t.name())).toList(),
                buildings.stream().flatMap(b -> Stream.concat(b.capacity().departments().stream(), b.extensions().stream().flatMap(e -> e.departments().stream())))
                        .distinct().sorted().toList(),
                OwnMissionRules.CAPABILITIES.entrySet().stream().map(e -> new Named(e.getKey(), e.getValue())).toList(),
                catalog.missionTemplates().stream().map(t -> new Template(t.key(), t.keyword(), t.org())).toList());
    }

    /** Legt einen Entwurf an. Er darf unvollständig sein. */
    @Transactional
    public long create(long userId, JsonNode input) {
        begin(userId);
        if (db.sql("SELECT count(*) FROM own_missions WHERE user_id = :user AND state = 'OWN'").param("user", userId).query(Long.class).single()
                >= settings.getLong("ownMissions.maxOwn")) {
            throw ApiException.conflict("Mehr eigene Einsätze gehen nicht. Lösche zuerst einen alten.");
        }
        long id = db.sql("INSERT INTO own_missions (user_id, state, data_json) VALUES (:user, 'OWN', '{}') RETURNING id").param("user", userId)
                .query(Long.class).single();
        store(id, input);
        return id;
    }

    /** @param base {@code updatedAt} des Stands, auf dem die Änderung beruht */
    @Transactional
    public void save(long userId, long id, JsonNode input, Instant base) {
        begin(userId);
        requireOwn(userId, id);
        if (base != null && !base.equals(db.sql("SELECT updated_at FROM own_missions WHERE id = :id").param("id", id).query((rs, i) -> Sql.instant(rs, "updated_at")).single())) {
            throw ApiException.conflict("Dieser Einsatz wurde inzwischen an anderer Stelle geändert. Öffne ihn noch einmal.");
        }
        store(id, input);
    }

    private void store(long id, JsonNode input) {
        ObjectNode data = clean(input, id);
        db.sql("UPDATE own_missions SET data_json = :data::jsonb, problem = :problem, updated_at = date_trunc('milliseconds', clock_timestamp()) WHERE id = :id")
                .param("data", json.write(data)).param("problem", problem(data), Types.VARCHAR).param("id", id).update();
    }

    private ObjectNode clean(JsonNode input, long origin) {
        requireShort(input);
        ObjectNode data = OwnMissionRules.clean(input, PREFIX + origin, settings.getDouble("ownMissions.creditsFactor"), fleet);
        filter.requireClean(OwnMissionRules.texts(data));
        return data;
    }

    private void requireShort(JsonNode input) {
        if (OwnMissionRules.isTooLong(input) || json.write(input).length() > MAX_CHARS) {
            throw ApiException.badRequest("Der Einsatz ist zu umfangreich.");
        }
    }

    private final OwnMissionRules.Fleet fleet = new OwnMissionRules.Fleet() {
        @Override
        public boolean together(String role, String other) {
            return catalog.vehicleTypes().stream().anyMatch(t -> t.hasRole(role) && t.hasRole(other));
        }

        @Override
        public long most(String capability) {
            Map<String, Long> alone = catalog.vehicleTypes().stream().filter(VehicleType::active)
                    .collect(Collectors.toMap(VehicleType::key, t -> t.capabilities().path(capability).asLong()));
            long carried = catalog.equipmentTypes().stream().filter(e -> e.active() && e.capabilities().path(capability).asLong() > 0)
                    .mapToLong(e -> e.capabilities().path(capability).asLong() + e.carriers().stream().mapToLong(c -> alone.getOrDefault(c, 0L)).max().orElse(0)).max().orElse(0);
            return Math.max(carried, alone.values().stream().mapToLong(Long::longValue).max().orElse(0));
        }
    };

    /** Was der Einsatz mit diesen Angaben bringt, auch halb fertig. Speichert nichts. */
    public OwnMissionRules.Pay pay(JsonNode input) {
        requireActive();
        requireShort(input);
        return OwnMissionRules.pay(input, settings.getDouble("ownMissions.creditsFactor"), fleet);
    }

    private String problem(ObjectNode data) {
        String problem = OwnMissionRules.problem(data, (int) maxSeconds(),
                catalog.missionTemplates().stream().map(MissionTemplate::key).filter(k -> !k.equals(data.path("key").asText())).collect(Collectors.toSet()));
        if (problem != null) {
            return problem;
        }
        try {
            content.checkMission(data);
            return templates.read(data).isPresent() ? null : "Der Einsatz enthält Angaben, mit denen das Spiel nichts anfangen kann.";
        } catch (ApiException e) {
            return e.getMessage().replaceFirst("^" + PREFIX + "\\d+: ", "");
        }
    }

    private void requireOwn(long userId, long id) {
        if (db.sql("SELECT 1 FROM own_missions WHERE id = :id AND user_id = :user AND state = 'OWN'").param("id", id).param("user", userId)
                .query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Diesen Einsatz gibt es nicht mehr.");
        }
    }

    /** Der eigene Einsatz, wie er gerade ist. Prüft noch einmal, denn Fahrzeuge und Gebäude können sich geändert haben. */
    private ObjectNode requireComplete(long userId, long id) {
        requireOwn(userId, id);
        ObjectNode data = (ObjectNode) json.read(db.sql("SELECT data_json FROM own_missions WHERE id = :id").param("id", id).query(String.class).single(), JsonNode.class);
        String problem = problem(data);
        if (problem != null) {
            throw ApiException.conflict(problem);
        }
        return data;
    }

    /** Löscht den Einsatz überall in der Galerie. Was schon im Spiel für alle steht, bleibt dort. */
    @Transactional
    public void delete(long userId, long id) {
        lock(userId);
        requireOwn(userId, id);
        db.sql("DELETE FROM own_missions WHERE id = :id").param("id", id).update();
    }

    @Transactional
    public void consent(long userId, long id, boolean consent) {
        lock(userId);
        requireOwn(userId, id);
        db.sql("UPDATE own_missions SET consent = :consent, consent_asked_at = CASE WHEN :consent THEN NULL ELSE consent_asked_at END WHERE id = :id")
                .param("consent", consent).param("id", id).update();
    }

    /** @param consent darf auch ins Spiel für alle */
    @Transactional
    public void submit(long userId, long id, boolean consent) {
        begin(userId);
        // Seit dem letzten Speichern kann sich geändert haben, was das Spiel für diesen Einsatz zahlt.
        store(id, requireComplete(userId, id));
        ObjectNode data = requireComplete(userId, id);
        db.sql("UPDATE own_missions SET consent = :consent WHERE id = :id").param("consent", consent).param("id", id).update();
        boolean waiting = db.sql("DELETE FROM own_missions WHERE origin_id = :id AND state IN ('PENDING', 'REJECTED') RETURNING state")
                .param("id", id).query(String.class).list().contains("PENDING");
        db.sql("INSERT INTO own_missions (user_id, origin_id, state, data_json) SELECT user_id, id, 'PENDING', data_json FROM own_missions WHERE id = :id")
                .param("id", id).update();
        // Eine neue Fassung einer Einreichung, die noch wartet, ist für das Team nichts Neues.
        if (!waiting) {
            news.add(ModerationNews.Kind.OWN_MISSION, userId, data.path("keyword").asText());
        }
    }

    /** Zieht die Einreichung und die freigegebene Fassung zurück. */
    @Transactional
    public void withdraw(long userId, long id) {
        lock(userId);
        requireOwn(userId, id);
        db.sql("DELETE FROM own_missions WHERE origin_id = :id").param("id", id).update();
    }

    /** @return Nummer des Einsatzes */
    public long trial(long userId, long id, long buildingId, boolean asCall) {
        requireActive();
        MissionTemplate t = templates.parse(requireComplete(userId, id));
        // Welche Gebäude es im Spiel dafür braucht, ist beim Ausprobieren egal.
        MissionTemplate free = new MissionTemplate(0, t.key(), t.keyword(), t.description(), t.org(), t.requirementsJson(), t.durationSeconds(), 0,
                JsonNodeFactory.instance.objectNode(), t.locationTypes(), t.weight(), t.escalations(), t.reinforcements(), t.patients(), t.prisoners(), t.call(),
                t.weather(), t.procedure(), t.extras());
        List<String> missing = shortfall.of(userId, List.of(free)).get(0);
        if (!missing.isEmpty()) {
            throw ApiException.conflict("Für den Probelauf fehlt dir noch: " + String.join(", ", missing) + ".");
        }
        return operations.trial(userId, buildingId, free, asCall);
    }

    /** Freigegebene Einsätze, die beliebtesten zuerst. @param org leer = alle */
    @Transactional(readOnly = true)
    public List<Entry> gallery(long viewer, String query, String org, int page) {
        requireActive();
        return withMissing(viewer, published(viewer, query, org, page));
    }

    /** Wie {@link #gallery}, auch bei abgeschalteter Funktion. Für das Team. */
    @Transactional(readOnly = true)
    public List<Entry> published(long viewer, String query, String org, int page) {
        return db.sql(ENTRY + " WHERE m.state = 'APPROVED' AND (:org = '' OR m.data_json ->> 'org' = :org) AND (strpos(lower(m.data_json ->> 'keyword'), :query) > 0 "
                        + "OR strpos(lower(u.name), :query) > 0) ORDER BY users DESC, m.id DESC LIMIT :limit OFFSET :offset").param("viewer", viewer).param("org", org)
                .param("query", query.trim().toLowerCase()).param("limit", PAGE).param("offset", (long) PAGE * page).query((rs, i) -> entry(rs)).list();
    }

    @Transactional
    public void adopt(long userId, long id) {
        requireActive();
        lock(userId);
        // Hält die Fassung fest, damit sie nicht gleichzeitig verschwindet.
        long author = db.sql("SELECT user_id FROM own_missions WHERE id = :id AND state = 'APPROVED' FOR KEY SHARE").param("id", id).query(Long.class).optional()
                .orElseThrow(OwnMissions::left);
        if (author == userId) {
            throw ApiException.conflict("Dein eigener Einsatz kommt ohnehin bei dir vor.");
        }
        if (db.sql("SELECT count(*) FROM own_mission_adoptions WHERE user_id = :user").param("user", userId).query(Long.class).single() >= settings.getLong("ownMissions.maxAdopted")) {
            throw ApiException.conflict("Mehr Einsätze kannst du nicht übernehmen. Lege zuerst einen anderen wieder ab.");
        }
        db.sql("INSERT INTO own_mission_adoptions (user_id, mission_id) VALUES (:user, :id) ON CONFLICT DO NOTHING").param("user", userId).param("id", id).update();
    }

    private static ApiException left() {
        return ApiException.notFound("Dieser Einsatz steht nicht mehr in der Galerie.");
    }

    @Transactional
    public void drop(long userId, long id) {
        db.sql("DELETE FROM own_mission_adoptions WHERE user_id = :user AND mission_id = :id").param("user", userId).param("id", id).update();
    }

    @Transactional
    public void report(long reporter, long id, String reason) {
        requireActive();
        db.sql("SELECT 1 FROM own_missions WHERE id = :id AND state = 'APPROVED' FOR KEY SHARE").param("id", id).query(Integer.class).optional().orElseThrow(OwnMissions::left);
        Entry mission = find(id);
        if (mission.authorId == reporter) {
            throw ApiException.conflict("Das ist dein eigener Einsatz.");
        }
        boolean known = db.sql("SELECT EXISTS (SELECT 1 FROM own_mission_reports WHERE mission_id = :id)").param("id", id).query(Boolean.class).single();
        db.sql("INSERT INTO own_mission_reports (mission_id, reporter_id, reason) VALUES (:id, :reporter, :reason) ON CONFLICT DO NOTHING")
                .param("id", id).param("reporter", reporter).param("reason", reason).update();
        if (!known) {
            news.add(ModerationNews.Kind.OWN_MISSION_REPORT, mission.authorId, mission.keyword());
        }
    }

    // Ab hier für das Team.

    @Transactional(readOnly = true)
    public List<Entry> pending(long viewer) {
        return db.sql(ENTRY + " WHERE m.state = 'PENDING' ORDER BY m.created_at, m.id LIMIT 50").param("viewer", viewer).query((rs, i) -> entry(rs)).list();
    }

    /** @param roles Rollen der Verfasser, über deren gemeldete Einsätze der Betrachter entscheiden darf */
    @Transactional(readOnly = true)
    public List<ReportCase> reports(long viewer, List<String> roles) {
        return db.sql(ENTRY + " WHERE u.role IN (:roles) AND EXISTS (SELECT 1 FROM own_mission_reports r WHERE r.mission_id = m.id) ORDER BY m.id LIMIT 50")
                .param("viewer", viewer).param("roles", roles).query((rs, i) -> entry(rs)).list().stream().map(e -> new ReportCase(e,
                        db.sql("SELECT u.name, r.reason, r.created_at FROM own_mission_reports r JOIN users u ON u.id = r.reporter_id WHERE r.mission_id = :id ORDER BY r.created_at LIMIT 20")
                                .param("id", e.id).query((rs, i) -> new Reporter(rs.getString(1), rs.getString(2), Sql.instant(rs, "created_at"))).list())).toList();
    }

    public long countOpen(List<String> roles) {
        return db.sql("SELECT (SELECT count(*) FROM own_missions WHERE state = 'PENDING') + (SELECT count(DISTINCT r.mission_id) FROM own_mission_reports r "
                + "JOIN own_missions m ON m.id = r.mission_id JOIN users u ON u.id = m.user_id WHERE u.role IN (:roles))").param("roles", roles).query(Long.class).single();
    }

    private static ApiException gone() {
        return ApiException.notFound("Diesen Einsatz hat der Spieler inzwischen geändert oder zurückgezogen, oder jemand anderes hat entschieden.");
    }

    public Entry find(long id) {
        return db.sql(ENTRY + " WHERE m.id = :id").param("viewer", 0).param("id", id).query((rs, i) -> entry(rs)).optional().orElseThrow(OwnMissions::gone);
    }

    /** Sperrt den Verfasser, danach ist der Stand fest. */
    private Entry require(long id, String state) {
        lock(find(id).authorId);
        return db.sql(ENTRY + " WHERE m.id = :id AND m.state = :state").param("viewer", 0).param("id", id).param("state", state).query((rs, i) -> entry(rs)).optional()
                .orElseThrow(OwnMissions::gone);
    }

    private long origin(long id) {
        return db.sql("SELECT origin_id FROM own_missions WHERE id = :id").param("id", id).query(Long.class).single();
    }

    /**
     * Gibt einen Einsatz frei. Eine neue Fassung ersetzt die alte unter derselben Nummer, so behalten sie alle, die ihn schon übernommen haben.
     *
     * @param base   {@code updatedAt} der Fassung, die das Team geprüft hat
     * @param edited vom Team überarbeitet, {@code null} = unverändert. Hier zählt auch die Vergütung darin
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry approve(long id, Instant base, JsonNode edited) {
        Entry entry = require(id, "PENDING");
        if (!entry.updatedAt.equals(base)) {
            throw gone();
        }
        store(id, entry.data, edited);
        boolean replaced = db.sql("""
                        UPDATE own_missions g SET data_json = p.data_json, updated_at = now() FROM own_missions p
                        WHERE p.id = :id AND g.origin_id = p.origin_id AND g.state = 'APPROVED'""").param("id", id).update() > 0;
        db.sql(replaced ? "DELETE FROM own_missions WHERE id = :id" : "UPDATE own_missions SET state = 'APPROVED', updated_at = now() WHERE id = :id").param("id", id).update();
        inbox.send(entry.authorId, "Dein Einsatz ist freigegeben", "Dein Einsatz „" + entry.keyword() + "“ steht jetzt in der Galerie und kann bei dir entstehen."
                + (edited == null ? "" : " Das Team hat vorher noch etwas daran angepasst."));
        return entry;
    }

    private static void requireSame(Entry entry, Instant base) {
        if (!entry.updatedAt.equals(base)) {
            throw ApiException.conflict("Dieser Einsatz wurde inzwischen geändert. Sieh ihn dir noch einmal an.");
        }
    }

    /** Ändert einen schon freigegebenen Einsatz. @param base {@code updatedAt} des Stands, auf dem die Änderung beruht */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry edit(long id, Instant base, JsonNode edited) {
        Entry entry = require(id, "APPROVED");
        requireSame(entry, base);
        store(id, entry.data, edited);
        return entry;
    }

    /** Prüft und speichert eine Fassung des Teams. Es darf auch die Vergütung bestimmen. */
    private void store(long id, JsonNode before, JsonNode edited) {
        ObjectNode data;
        if (edited == null) {
            data = before.deepCopy();
        } else {
            data = clean(edited, origin(id));
            if (edited.path("credits").isIntegralNumber()) {
                data.put("credits", edited.path("credits").asLong());
            }
            for (int i = 0; i < data.path("reinforcements").size(); i++) {
                JsonNode credits = edited.path("reinforcements").path(i).path("credits");
                if (credits.isIntegralNumber()) {
                    ((ObjectNode) data.path("reinforcements").get(i)).put("credits", credits.asLong());
                }
            }
        }
        String problem = problem(data);
        if (problem != null) {
            throw ApiException.badRequest(problem);
        }
        db.sql("UPDATE own_missions SET data_json = :data::jsonb, updated_at = clock_timestamp() WHERE id = :id").param("data", json.write(data)).param("id", id).update();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Entry reject(long id, String reason) {
        Entry entry = require(id, "PENDING");
        db.sql("UPDATE own_missions SET state = 'REJECTED', reason = :reason, updated_at = now() WHERE id = :id").param("id", id).param("reason", reason).update();
        inbox.send(entry.authorId, "Dein Einsatz ist noch nicht freigegeben", "Dein Einsatz „" + entry.keyword() + "“ kommt so nicht in die Galerie. Begründung: " + reason
                + "\n\nDu kannst ihn ändern und neu einreichen.");
        return entry;
    }

    /** Nimmt einen Einsatz aus der Galerie, auch bei allen, die ihn übernommen haben. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry remove(long id, String reason) {
        Entry entry = require(id, "APPROVED");
        db.sql("DELETE FROM own_missions WHERE id = :id").param("id", id).update();
        inbox.send(entry.authorId, "Dein Einsatz steht nicht mehr in der Galerie", "Das Team hat deinen Einsatz „" + entry.keyword() + "“ aus der Galerie genommen. Begründung: " + reason);
        return entry;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void closeReports(long id) {
        if (db.sql("DELETE FROM own_mission_reports WHERE mission_id = :id").param("id", id).update() == 0) {
            throw ApiException.notFound("Diese Meldungen hat schon jemand bearbeitet.");
        }
    }

    /** Bittet den Verfasser per Post um sein Einverständnis. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry askConsent(long id) {
        Entry entry = require(id, "APPROVED");
        if (entry.consent) {
            throw ApiException.conflict("Der Spieler ist schon einverstanden.");
        }
        if (db.sql("UPDATE own_missions SET consent_asked_at = now() WHERE id = :id AND (consent_asked_at IS NULL OR consent_asked_at < :before)")
                .param("id", origin(id)).param("before", Sql.ts(Sql.now().minus(Duration.ofDays(ASK_AGAIN_DAYS)))).update() == 0) {
            throw ApiException.conflict("Darum hat das Team in den letzten " + ASK_AGAIN_DAYS + " Tagen schon gebeten.");
        }
        inbox.send(entry.authorId, "Darf dein Einsatz ins Spiel?", "Das Team möchte deinen Einsatz „" + entry.keyword() + "“ für alle Spieler ins Spiel aufnehmen. "
                + "Bist du einverstanden, setze unter „Übersicht“, „Eigene Einsätze“ dort den Haken „Darf ins Spiel für alle“.");
        return entry;
    }

    /**
     * Übernimmt die freigegebene Fassung ins Spiel für alle. Beim ersten Mal bekommt der Verfasser dafür eine Belohnung.
     *
     * @param base {@code updatedAt} der Fassung, die das Team gesehen hat
     * @param log  läuft in derselben Transaktion
     */
    public void takeOver(long id, Instant base, String adminName, Consumer<Entry> log) {
        Entry[] taken = new Entry[1];
        content.save(ContentService.Kind.MISSION_TEMPLATES, () -> {
            Entry entry = require(id, "APPROVED");
            requireSame(entry, base);
            if (!entry.consent) {
                throw ApiException.conflict("Der Spieler ist nicht einverstanden, dass sein Einsatz ins Spiel für alle kommt.");
            }
            taken[0] = entry;
            return List.of(new Change(entry.data, true));
        }, adminName, () -> {
            Entry entry = taken[0];
            long origin = origin(id);
            long reward = settings.getLong("ownMissions.reward");
            boolean first = db.sql("SELECT NOT rewarded FROM own_missions WHERE id = :id").param("id", origin).query(Boolean.class).single();
            db.sql("UPDATE own_missions SET template_key = :key, rewarded = true WHERE id = :id").param("key", entry.data.path("key").asText()).param("id", origin).update();
            if (first && reward > 0) {
                economy.book(entry.authorId, reward, "Dein Einsatz ist im Spiel", "own_mission", origin);
            }
            inbox.send(entry.authorId, "Dein Einsatz ist im Spiel", "„" + entry.keyword() + "“ kann jetzt bei allen Spielern entstehen. Danke, dass du das Spiel mitentwickelst!"
                    + (first && reward > 0 ? " Dafür bekommst du " + String.format(Locale.GERMANY, "%,d", reward) + " Credits." : ""));
            log.accept(entry);
        });
    }

    /** Wer gesperrt ist, kann nichts bauen oder einreichen. Was schon in der Galerie steht, bleibt, bis das Team es herausnimmt. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void setBlocked(long userId, boolean blocked, String reason) {
        if (db.sql("UPDATE users SET own_missions_blocked = :blocked WHERE id = :user AND own_missions_blocked <> :blocked").param("user", userId).param("blocked", blocked).update() == 0) {
            throw ApiException.conflict(blocked ? "Dieses Konto ist schon gesperrt." : "Dieses Konto ist nicht gesperrt.");
        }
        inbox.send(userId, blocked ? "Einsätze bauen gesperrt" : "Einsätze bauen wieder möglich", blocked
                ? "Das Team hat das Bauen eigener Einsätze für dein Konto gesperrt. Begründung: " + reason : "Du kannst wieder eigene Einsätze bauen und einreichen.");
    }

    @Transactional(readOnly = true)
    public Set<Long> blockedAmong(Set<Long> users) {
        return users.isEmpty() ? Set.of() : Set.copyOf(db.sql("SELECT id FROM users WHERE own_missions_blocked AND id IN (:ids)").param("ids", users).query(Long.class).list());
    }
}
