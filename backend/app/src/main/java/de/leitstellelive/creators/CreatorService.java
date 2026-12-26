package de.leitstellelive.creators;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.RewardsChanged;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.rewards.BoosterService.Gift;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService.Scope;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.SessionUser;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creator-Codes. Wer sich mit einem Code registriert, bekommt eine Belohnung. Der Creator bekommt seine, sobald die Zahl
 * der Registrierungen eine Stufe erreicht.
 */
@Service
public class CreatorService {

    /** @param points Punkte für den Rang */
    public record Reward(long credits, long points, List<Gift> boosters) {
        public boolean empty() {
            return credits == 0 && points == 0 && boosters.isEmpty();
        }
    }

    /** @param count ab so vielen Registrierungen */
    public record Stage(int count, Reward reward) {
    }

    /**
     * @param welcome für jeden, der den Code eingibt
     * @param stages  für den Creator, nach Anzahl geordnet
     */
    public record Plan(Reward welcome, List<Stage> stages) {
    }

    /** @param note Bemerkung, nur für das Team */
    public record Code(long id, String code, long userId, String owner, boolean active, String note, Plan plan, Instant createdAt,
                       int registrations) {
    }

    /**
     * Was jeder über einen Creator sehen darf.
     *
     * @param players so viele haben sich mit dem Code registriert
     * @param fresh   davon in den letzten 7 Tagen
     * @param active  davon in den letzten 7 Tagen im Spiel
     */
    public record Card(String owner, String code, int players, int fresh, int active) {
    }

    /** @param reachedAt {@code null}, solange die Stufe noch aussteht */
    public record Step(int count, Reward reward, Instant reachedAt) {
    }

    /** Sicht des Creators auf einen eigenen Code. */
    public record Own(String code, boolean active, int registrations, Reward welcome, List<Step> steps) {
    }

    /** Was jemand vor dem Eingeben über den Code erfährt. */
    public record Offer(String code, String creator, Reward reward) {
    }

    /** @param shared meldete sich schon aus demselben Netz an wie der Creator oder ein anderer mit diesem Code */
    public record Player(long id, String name, boolean late, boolean shared, Instant createdAt) {
    }

    private static final String SOURCE = "Creator-Code";
    private static final TypeReference<List<Stage>> STAGES = new TypeReference<>() {
    };
    private static final String SELECT = "SELECT c.*, u.name AS owner, (SELECT count(*) FROM creator_uses x WHERE x.code_id = c.id) AS registrations "
            + "FROM creator_codes c JOIN users u ON u.id = c.user_id ";
    private static final Gift CREDITS = gift(Kind.CREDITS, 60);
    /** Auslieferungszustand der Vorlage. */
    static final Plan DEFAULT = new Plan(new Reward(10_000, 500, List.of(CREDITS)), List.of(
            stage(1, 5_000, 1_000), stage(3, 10_000, 2_000),
            stage(5, 20_000, 4_000, CREDITS), stage(10, 40_000, 8_000, gift(Kind.SPEED, 120)),
            stage(15, 60_000, 12_000, gift(Kind.WORK, 120)), stage(20, 80_000, 16_000, gift(Kind.BUILD, 180)),
            stage(25, 120_000, 25_000, gift(Kind.CREDITS, 240)),
            stage(50, 250_000, 50_000, gift(Kind.CREDITS, 360), gift(Kind.BUILD, 360)),
            stage(75, 400_000, 80_000, gift(Kind.CREDITS, 480), gift(Kind.WORK, 480)),
            stage(100, 600_000, 120_000, gift(Kind.CREDITS, 720), gift(Kind.WORK, 720), gift(Kind.BUILD, 720)),
            stage(200, 1_250_000, 250_000, gift(Kind.CREDITS, 1440), gift(Kind.WORK, 1440), gift(Kind.BUILD, 1440)),
            stage(500, 3_000_000, 600_000, gift(Kind.CREDITS, 2880), gift(Kind.WORK, 2880), gift(Kind.BUILD, 2880), gift(Kind.TRAINING, 2880)),
            stage(1000, 7_500_000, 1_500_000, gift(Kind.CREDITS, 5760), gift(Kind.WORK, 5760), gift(Kind.BUILD, 5760),
                    gift(Kind.TRAINING, 5760), gift(Kind.SPEED, 5760))));

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final EconomyService economy;
    private final BoosterService boosters;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;

    CreatorService(JdbcClient db, Json json, GameSettings settings, EconomyService economy, BoosterService boosters, InboxService inbox,
                   ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.economy = economy;
        this.boosters = boosters;
        this.inbox = inbox;
        this.events = events;
    }

    private static Gift gift(Kind kind, int minutes) {
        return new Gift(kind, Scope.PLAYER, 2, minutes);
    }

    private static Stage stage(int count, long credits, long points, Gift... gifts) {
        return new Stage(count, new Reward(credits, points, List.of(gifts)));
    }

    public boolean enabled() {
        return settings.getBoolean("feature.creatorCodes");
    }

    /** Lohnt sich das Eingabefeld? Ohne gültigen Code bleibt es weg. */
    public boolean open() {
        return enabled() && db.sql("SELECT EXISTS (SELECT 1 FROM creator_codes WHERE active)").query(Boolean.class).single();
    }

    /** Hat dieser Spieler einen eigenen Code? */
    public boolean isCreator(long userId) {
        return enabled() && db.sql("SELECT EXISTS (SELECT 1 FROM creator_codes WHERE user_id = :id)").param("id", userId).query(Boolean.class).single();
    }

    /** Alle aktiven Codes, die mit den meisten Spielern zuerst. */
    public List<Card> cards() {
        return db.sql("SELECT u.name AS owner, c.code, count(p.id) AS players, count(p.id) FILTER (WHERE x.created_at > now() - interval '7 days') AS fresh, "
                        + "count(p.id) FILTER (WHERE p.last_seen > now() - interval '7 days') AS active "
                        + "FROM creator_codes c JOIN users u ON u.id = c.user_id LEFT JOIN creator_uses x ON x.code_id = c.id LEFT JOIN users p ON p.id = x.user_id "
                        + "WHERE c.active AND (u.banned_until IS NULL OR u.banned_until < now()) GROUP BY c.id, u.name ORDER BY players DESC, lower(u.name), c.id")
                .query(Card.class).list();
    }

    public Offer offer(String code) {
        Code found = valid(code);
        return new Offer(found.code, found.owner, reachable(found.plan.welcome));
    }

    /** Ohne eingeschaltete Booster zeigt das Spiel sie auch nicht an, vergeben werden sie trotzdem für später. */
    private Reward reachable(Reward reward) {
        return boosters.enabled() ? reward : new Reward(reward.credits, reward.points, List.of());
    }

    private Code valid(String code) {
        return Optional.of(code.trim()).filter(c -> enabled())
                .flatMap(c -> db.sql(SELECT + "WHERE lower(c.code) = :code AND c.active").param("code", c.toLowerCase(Locale.ROOT)).query(this::map).optional())
                .orElseThrow(() -> ApiException.badRequest("Diesen Creator-Code gibt es nicht. Prüfe die Schreibweise oder lass das Feld leer."));
    }

    /**
     * Registriert jemanden und löst dabei den Code ein. Beides klappt zusammen oder gar nicht.
     *
     * @param code     leer ohne Code
     * @param register legt das Konto an
     */
    @Transactional
    public SessionUser join(String code, Supplier<SessionUser> register) {
        boolean given = code != null && !code.isBlank();
        if (given) {
            valid(code);
        }
        SessionUser user = register.get();
        if (given) {
            use(user.id(), code, false);
        }
        return user;
    }

    /**
     * Fragt jemanden, der bei der Einführung schon registriert war, ob er einen Code nachtragen möchte. Zählt mit.
     *
     * @return ob gefragt wird
     */
    @Transactional
    public boolean ask(long userId) {
        return enabled() && db.sql("UPDATE users u SET creator_asks = creator_asks + 1, creator_asked_at = now() WHERE id = :id AND creator_asks < :max "
                        + "AND NOT EXISTS (SELECT 1 FROM creator_uses x WHERE x.user_id = u.id) "
                        + "AND EXISTS (SELECT 1 FROM creator_codes c WHERE c.active AND c.user_id <> u.id)")
                .param("id", userId).param("max", settings.getLong("creator.asks")).update() > 0;
    }

    /** Der Spieler hat keinen Code und möchte nicht mehr gefragt werden. */
    @Transactional
    public void decline(long userId) {
        db.sql("UPDATE users SET creator_asks = NULL WHERE id = :id").param("id", userId).update();
    }

    /** Nachträglich, nur innerhalb eines Tages, nachdem das Spiel danach gefragt hat. */
    @Transactional
    public Reward redeem(long userId, String code) {
        if (!db.sql("SELECT creator_asks IS NOT NULL AND coalesce(creator_asked_at > now() - interval '1 day', false) FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Einen Creator-Code gibt man bei der Registrierung ein. Danach geht es nicht mehr.");
        }
        return use(userId, code, true);
    }

    private Reward use(long userId, String text, boolean late) {
        // Der Code zuerst, damit zwei gleichzeitige Registrierungen nacheinander zählen, dann beide Konten in fester Reihenfolge.
        Code code = lock(valid(text).id);
        db.sql("SELECT id FROM users WHERE id IN (:a, :b) ORDER BY id FOR UPDATE").param("a", userId).param("b", code.userId).query(Long.class).list();
        if (code.userId == userId) {
            throw ApiException.conflict("Das ist dein eigener Code. Gib ihn an andere weiter.");
        }
        if (db.sql("INSERT INTO creator_uses (user_id, code_id, late) VALUES (:user, :code, :late) ON CONFLICT DO NOTHING")
                .param("user", userId).param("code", code.id).param("late", late).update() == 0) {
            throw ApiException.conflict("Du hast schon einen Creator-Code eingegeben.");
        }
        hand(userId, code.plan.welcome, SOURCE + " " + code.code, code.id);
        settle(code.id);
        events.publishEvent(new RewardsChanged(code.userId));
        return reachable(code.plan.welcome);
    }

    private Code lock(long id) {
        db.sql("SELECT id FROM creator_codes WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
        return require(id);
    }

    /** Zahlt alle erreichten Stufen aus, jede nur einmal. Der Code muss gesperrt sein. */
    private void settle(long id) {
        Code code = require(id);
        for (Stage stage : code.plan.stages) {
            if (stage.count <= code.registrations && db.sql("INSERT INTO creator_claims (code_id, count) VALUES (:code, :count) ON CONFLICT DO NOTHING")
                    .param("code", id).param("count", stage.count).update() > 0) {
                String people = stage.count == 1 ? "1 Registrierung" : String.format(Locale.GERMANY, "%,d Registrierungen", stage.count);
                hand(code.userId, stage.reward, SOURCE + ": " + people, id);
                inbox.send(code.userId, "Creator-Belohnung: " + people, "Mit deinem Code " + code.code + " hast du " + people
                        + " erreicht. Deine Belohnung: " + text(stage.reward) + ". Danke, dass du neue Spieler zu Leitstelle-Live bringst!");
            }
        }
    }

    private static String text(Reward reward) {
        List<String> parts = new java.util.ArrayList<>();
        if (reward.credits > 0) {
            parts.add(String.format(Locale.GERMANY, "%,d Credits", reward.credits));
        }
        if (reward.points > 0) {
            parts.add(String.format(Locale.GERMANY, "%,d Rangpunkte", reward.points));
        }
        reward.boosters.forEach(b -> parts.add(b.label()));
        return String.join(" · ", parts);
    }

    private void hand(long userId, Reward reward, String reason, long codeId) {
        reward.boosters.forEach(g -> boosters.give(userId, g, reason));
        economy.award(userId, reward.credits, reward.points, reason, "creator", codeId);
        events.publishEvent(new RewardsChanged(userId));
    }

    /** Eigene Codes mit Stand und Stufen. Namen der Geworbenen erfährt der Creator nicht. */
    public List<Own> own(long userId) {
        if (!enabled()) {
            return List.of();
        }
        return db.sql(SELECT + "WHERE c.user_id = :id ORDER BY c.id").param("id", userId).query(this::map).list().stream().map(c -> {
            Map<Integer, Instant> reached = new HashMap<>();
            db.sql("SELECT count, reached_at FROM creator_claims WHERE code_id = :id").param("id", c.id)
                    .query(rs -> {
                        reached.put(rs.getInt("count"), Sql.instant(rs, "reached_at"));
                    });
            return new Own(c.code, c.active, c.registrations, reachable(c.plan.welcome),
                    c.plan.stages.stream().map(s -> new Step(s.count, reachable(s.reward), reached.get(s.count))).toList());
        }).toList();
    }

    public List<Code> all() {
        return db.sql(SELECT + "ORDER BY registrations DESC, lower(c.code)").query(this::map).list();
    }

    public Optional<Code> find(long id) {
        return db.sql(SELECT + "WHERE c.id = :id").param("id", id).query(this::map).optional();
    }

    private Code require(long id) {
        return find(id).orElseThrow(() -> ApiException.notFound("Diesen Code gibt es nicht mehr."));
    }

    public List<Player> players(long id) {
        return db.sql("SELECT u.id, u.name, x.late, x.created_at, EXISTS (SELECT 1 FROM login_log l JOIN login_log o ON o.ip = l.ip AND o.user_id <> l.user_id "
                        + "WHERE l.user_id = u.id AND l.kind <> 'FAILED' AND o.kind <> 'FAILED' AND (o.user_id = (SELECT c.user_id FROM creator_codes c WHERE c.id = :id) "
                        + "OR o.user_id IN (SELECT y.user_id FROM creator_uses y WHERE y.code_id = :id))) AS shared FROM creator_uses x JOIN users u ON u.id = x.user_id WHERE x.code_id = :id AND NOT u.social "
                        + "ORDER BY x.created_at DESC, u.id DESC LIMIT 1000").param("id", id)
                .query((rs, i) -> new Player(rs.getLong("id"), rs.getString("name"), rs.getBoolean("late"), rs.getBoolean("shared"), Sql.instant(rs, "created_at"))).list();
    }

    /**
     * Neue Stufen, die der Creator schon erreicht hat, gibt es sofort. Schon ausgezahlte ändern sich nicht mehr.
     *
     * @param id 0 für einen neuen Code
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long save(long id, String code, long userId, boolean active, String note, Plan plan) {
        if (id != 0) {
            Code before = lock(id);
            if (before.userId != userId && (before.registrations > 0 || db.sql("SELECT EXISTS (SELECT 1 FROM creator_claims WHERE code_id = :id)")
                    .param("id", id).query(Boolean.class).single())) {
                throw ApiException.conflict("Mit diesem Code hat sich schon jemand registriert, er bleibt bei seinem Spieler. Lege für einen anderen Spieler einen neuen an.");
            }
        }
        long saved;
        try {
            var statement = id == 0
                    ? db.sql("INSERT INTO creator_codes (code, user_id, active, note, welcome_json, stages_json) "
                            + "VALUES (:code, :user, :active, :note, :welcome::jsonb, :stages::jsonb) RETURNING id")
                    : db.sql("UPDATE creator_codes SET code = :code, user_id = :user, active = :active, note = :note, "
                            + "welcome_json = :welcome::jsonb, stages_json = :stages::jsonb WHERE id = :id RETURNING id").param("id", id);
            saved = statement.param("code", code).param("user", userId).param("active", active).param("note", note)
                    .param("welcome", json.write(plan.welcome)).param("stages", json.write(plan.stages)).query(Long.class).single();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Diesen Code gibt es schon.");
        }
        settle(saved);
        events.publishEvent(new WorldChanged());
        return saved;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void activate(long id, boolean active) {
        db.sql("UPDATE creator_codes SET active = :active WHERE id = :id").param("active", active).param("id", id).update();
        events.publishEvent(new WorldChanged());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(long id) {
        db.sql("DELETE FROM creator_codes WHERE id = :id").param("id", id).update();
        events.publishEvent(new WorldChanged());
    }

    /** Zählt eine Registrierung nicht mehr mit. Der Spieler kann trotzdem keinen anderen Code eingeben. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void discount(long id, long userId) {
        if (db.sql("UPDATE creator_uses SET code_id = NULL WHERE code_id = :id AND user_id = :user").param("id", id).param("user", userId).update() == 0) {
            throw ApiException.notFound("Diese Registrierung zählt schon nicht mehr.");
        }
        events.publishEvent(new RewardsChanged(require(id).userId));
    }

    /** Vorlage für neue Codes. */
    public Plan plan() {
        return db.sql("SELECT welcome_json, stages_json FROM creator_plan").query(this::plan).optional().orElse(DEFAULT);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void savePlan(Plan plan) {
        db.sql("INSERT INTO creator_plan (welcome_json, stages_json) VALUES (:welcome::jsonb, :stages::jsonb) "
                        + "ON CONFLICT (id) DO UPDATE SET welcome_json = excluded.welcome_json, stages_json = excluded.stages_json")
                .param("welcome", json.write(plan.welcome)).param("stages", json.write(plan.stages)).update();
    }

    private Plan plan(ResultSet rs, int row) throws SQLException {
        return new Plan(json.read(rs.getString("welcome_json"), Reward.class),
                Collections.unmodifiableList(json.read(rs.getString("stages_json"), STAGES)));
    }

    private Code map(ResultSet rs, int row) throws SQLException {
        return new Code(rs.getLong("id"), rs.getString("code"), rs.getLong("user_id"), rs.getString("owner"), rs.getBoolean("active"),
                rs.getString("note"), plan(rs, row), Sql.instant(rs, "created_at"), rs.getInt("registrations"));
    }
}
