package de.leitstellelive.recruiting;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.CampaignFinished;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.recruiting.Rating.Source;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.staff.PersonnelService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Personalwerbung. Neue Leute lassen sich nicht einstellen, sie melden sich über die Laufzeit einer Aktion verteilt.
 * Freiwillige Feuerwehren beschreiben ihre Öffentlichkeitsarbeit selbst, sie kostet nichts und wird bewertet, oder
 * lassen sie gegen Credits planen. Alle anderen Wachen schalten Werbung gegen Credits.
 */
@Service
public class CampaignService implements JobHandler {

    /** Nächste Person kommt oder die Aktion endet. */
    static final String STEP_JOB = "campaign.step";
    /** So viele frühere Beschreibungen eines Spielers dürfen sich nicht wiederholen. */
    private static final int REMEMBERED = 20;
    /** Geplante Aktionen nach Stärke, die schwächste zuerst. */
    private static final List<List<String>> PLANS = List.of(
            List.of("Aushänge beim Bäcker, im Supermarkt und im Rathaus", "Flyer in alle Briefkästen rund um die Wache"),
            List.of("Infostand auf dem Wochenmarkt mit Fahrzeug zum Anfassen", "Beitrag im Ortsblatt und ein Schnupperabend auf der Wache"),
            List.of("Besuche in Schulen und Vereinen, danach eine Übung zum Mitmachen", "Löschvorführung auf dem Stadtfest mit Infostand"),
            List.of("Tag der offenen Tür mit Fahrzeugschau, Vorführungen und Probedienst", "Nacht der Technik auf der Wache mit Probesitzen und Schauübung"),
            List.of("Aktionswoche mit Schulbesuchen, großer Schauübung, Videos und Tag der offenen Tür",
                    "Gemeinsame Werbewoche mit Vereinen, Betrieben und Schulen, zum Abschluss ein Familienfest auf der Wache"));

    /**
     * @param questions Rückfragen, bevor es eine Bewertung gibt, sonst leer
     * @param building  Stand der Wache, mit der Aktion, falls sie begonnen hat
     */
    public record Outcome(boolean started, int strength, String reason, Source ratedBy, List<String> questions, Building building) {
    }

    private record Running(long id, long userId, long buildingId, int planned, int reported, int joined,
                           Instant startedAt, Instant endsAt) {

        /** Die Meldungen verteilen sich gleichmäßig, die erste kommt nach einem halben Abstand. */
        int dueAt(Instant now) {
            if (!now.isBefore(endsAt)) {
                return planned;
            }
            double share = (double) Duration.between(startedAt, now).toMillis()
                    / Duration.between(startedAt, endsAt).toMillis();
            return (int) Math.floor(share * planned + 0.5);
        }

        Instant next(int reported) {
            if (reported >= planned) {
                return endsAt;
            }
            long total = Duration.between(startedAt, endsAt).toMillis();
            return startedAt.plusMillis((long) Math.ceil(total * (reported + 0.5) / planned));
        }
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final PersonnelService personnel;
    private final EconomyService economy;
    private final AiRater ai;
    private final RuleRater rules;
    private final GameSettings settings;
    private final BoosterService boosters;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    CampaignService(JdbcClient db, BuildingService buildings, PersonnelService personnel, EconomyService economy,
                    AiRater ai, RuleRater rules, GameSettings settings, BoosterService boosters, JobService jobs,
                    ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.buildings = buildings;
        this.personnel = personnel;
        this.economy = economy;
        this.ai = ai;
        this.rules = rules;
        this.settings = settings;
        this.boosters = boosters;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Schaltet Werbung gegen Credits. */
    @Transactional
    public Building advertise(long userId, long buildingId, int strength, int days) {
        Building building = buildings.lock(buildingId).orElse(null);
        requireReady(building, userId, false);
        insert(userId, buildingId, "PAID", "RUNNING", strength, days, null, null, null);
        // Vor der Buchung, damit der Generator-Job wie im Einsatzablauf vor dem Konto gesperrt wird.
        events.publishEvent(new BuildingChanged(userId, buildingId));
        economy.book(userId, -settings.getLong("campaigns.costPerDay") * strength * days,
                "Personalwerbung: " + building.name(), "campaign", buildingId);
        buildings.requireFirstVehicleAffordable(userId);
        return buildings.find(buildingId).orElseThrow();
    }

    /** Lässt die Öffentlichkeitsarbeit einer ehrenamtlichen Wache gegen Credits planen, ohne eigene Beschreibung und Bewertung. */
    @Transactional
    public Building plan(long userId, long buildingId, int strength, int days) {
        Building building = buildings.lock(buildingId).orElse(null);
        requireReady(building, userId, true);
        db.sql("UPDATE campaigns SET state = 'ANSWERED' WHERE building_id = :id AND state = 'ASKED'").param("id", buildingId).update();
        List<String> plans = PLANS.get(strength - 1);
        insert(userId, buildingId, "PUBLIC", "RUNNING", strength, days, null,
                plans.get(ThreadLocalRandom.current().nextInt(plans.size())), null);
        // Reihenfolge wie in advertise.
        events.publishEvent(new BuildingChanged(userId, buildingId));
        economy.book(userId, -settings.getLong("campaigns.planCostPerDay") * strength * days,
                "Geplante Werbeaktion: " + building.name(), "campaign", buildingId);
        buildings.requireFirstVehicleAffordable(userId);
        return buildings.find(buildingId).orElseThrow();
    }

    /** Eine Beschreibung, zu der noch Antworten fehlen. */
    private record Asked(long id, String text, int days, Rating rating) {
    }

    /** Bewertet die beschriebene Aktion und startet sie, wenn sie etwas taugt. Fehlen Angaben, gibt es zuerst Rückfragen. */
    public Outcome publicRelations(long userId, long buildingId, String text, int days) {
        requireReady(buildings.find(buildingId).orElse(null), userId, true);
        requireNew(userId, text);
        // Die Bewertung kann einige Sekunden dauern und gehört deshalb nicht in die Transaktion.
        Rating rating = rate(text);
        if (rating.questions().isEmpty() || !settings.getBoolean("campaigns.questions")) {
            return decide(userId, buildingId, text, days, rating);
        }
        return tx.execute(status -> {
            requireReady(buildings.lock(buildingId).orElse(null), userId, true);
            requireNew(userId, text);
            db.sql("UPDATE campaigns SET state = 'ANSWERED' WHERE building_id = :id AND state = 'ASKED'").param("id", buildingId)
                    .update();
            long id = insert(userId, buildingId, "PUBLIC", "ASKED", rating.strength(), days, text, rating.reason(), rating.source());
            db.sql("UPDATE campaigns SET questions = :questions WHERE id = :id")
                    .param("questions", rating.questions().toArray(String[]::new)).param("id", id).update();
            return new Outcome(false, 0, null, rating.source(), rating.questions(), buildings.find(buildingId).orElseThrow());
        });
    }

    /**
     * Ergänzt die Antworten auf die Rückfragen und bewertet dann endgültig.
     *
     * @param answers je Rückfrage eine, leere sind erlaubt. Ohne jede Antwort gilt die erste Einschätzung
     */
    public Outcome answer(long userId, long buildingId, List<String> answers) {
        requireReady(buildings.find(buildingId).orElse(null), userId, true);
        Asked asked = db.sql("SELECT * FROM campaigns WHERE building_id = :id AND user_id = :user AND state = 'ASKED'")
                .param("id", buildingId).param("user", userId).query((rs, i) -> new Asked(rs.getLong("id"), rs.getString("description"),
                        rs.getInt("days"), new Rating(rs.getInt("strength"), rs.getString("reason"), Source.valueOf(rs.getString("rated_by")),
                        List.of((String[]) rs.getArray("questions").getArray())))).optional()
                .orElseThrow(CampaignService::nothingAsked);
        StringBuilder text = new StringBuilder(asked.text);
        for (int i = 0; i < Math.min(answers.size(), asked.rating.questions().size()); i++) {
            if (!answers.get(i).isBlank()) {
                text.append("\n\nRückfrage: ").append(asked.rating.questions().get(i)).append("\nAntwort: ").append(answers.get(i).strip());
            }
        }
        boolean silent = text.length() == asked.text.length();
        // Vor der Bewertung, sonst fragte eine schon bekannte Aktion die KI bei jedem Versuch erneut.
        requireNew(userId, text.toString());
        // Vor der Bewertung beansprucht, sonst fragten gleichzeitige Antworten die KI beliebig oft.
        if (db.sql("UPDATE campaigns SET state = 'ANSWERED' WHERE id = :id AND state = 'ASKED'").param("id", asked.id).update() == 0) {
            throw nothingAsked();
        }
        try {
            return decide(userId, buildingId, text.toString(), asked.days, silent ? asked.rating : rate(text.toString()));
        } catch (RuntimeException e) {
            db.sql("UPDATE campaigns SET state = 'ASKED' WHERE id = :id AND NOT EXISTS (SELECT 1 FROM campaigns c "
                    + "WHERE c.building_id = :building AND c.state IN ('ASKED', 'RUNNING'))").param("id", asked.id)
                    .param("building", buildingId).update();
            throw e;
        }
    }

    private static ApiException nothingAsked() {
        return ApiException.conflict("Zu dieser Aktion gibt es keine offenen Rückfragen mehr.");
    }

    private Outcome decide(long userId, long buildingId, String text, int days, Rating rating) {
        boolean started = rating.strength() > 0;
        return tx.execute(status -> {
            requireReady(buildings.lock(buildingId).orElse(null), userId, true);
            requireNew(userId, text);
            db.sql("UPDATE campaigns SET state = 'ANSWERED' WHERE building_id = :id AND state = 'ASKED'").param("id", buildingId)
                    .update();
            insert(userId, buildingId, "PUBLIC", started ? "RUNNING" : "REJECTED", rating.strength(), days, text,
                    rating.reason(), rating.source());
            if (started) {
                events.publishEvent(new BuildingChanged(userId, buildingId));
            }
            return new Outcome(started, rating.strength(), rating.reason(), rating.source(), List.of(),
                    buildings.find(buildingId).orElseThrow());
        });
    }

    /** Bewertungen durch die KI in den letzten 24 Stunden. */
    public long ratedByAi() {
        return db.sql("SELECT count(*) FROM campaigns WHERE rated_by = 'AI' AND started_at > :since")
                .param("since", Sql.ts(Sql.now().minus(Duration.ofDays(1)))).query(Long.class).single();
    }

    private Rating rate(String text) {
        Optional<Rating> rating = Optional.empty();
        if (ai.active()) {
            if (ratedByAi() < settings.getLong("campaigns.aiPerDay")) {
                rating = ai.rate(text);
            }
        }
        return rating.orElseGet(() -> rules.rate(text));
    }

    private static void requireReady(Building building, long userId, boolean volunteer) {
        if (building == null || building.userId() != userId || building.allianceId() != null
                || building.personnelCapacity() == 0) {
            throw ApiException.notFound("Wache nicht gefunden.");
        }
        if (building.volunteer() != volunteer) {
            throw ApiException.conflict(volunteer ? "Öffentlichkeitsarbeit gibt es nur bei ehrenamtlichen Wachen."
                    : "Eine ehrenamtliche Wache wirbt nicht mit Credits, sondern mit Öffentlichkeitsarbeit.");
        }
        if (building.campaign() != null) {
            throw ApiException.conflict("Auf dieser Wache läuft schon eine Personalwerbung.");
        }
        if (building.personnel() >= building.personnelCapacity()) {
            throw ApiException.conflict("Hier ist nur Platz für " + building.personnelCapacity() + " Personen.");
        }
    }

    private void requireNew(long userId, String text) {
        boolean known = db.sql("SELECT description FROM campaigns WHERE user_id = :user AND description IS NOT NULL "
                        + "AND state NOT IN ('ASKED', 'ANSWERED') "
                        + "ORDER BY started_at DESC, id DESC LIMIT " + REMEMBERED).param("user", userId)
                .query(String.class).list().stream().anyMatch(t -> normalized(t).equals(normalized(text)));
        if (known) {
            throw ApiException.conflict("Diese Aktion hattest du schon. Lass dir etwas Neues einfallen.");
        }
    }

    private static String normalized(String text) {
        return text.toLowerCase(Locale.GERMAN).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    /** @param days Laufzeit 1 bis 3, in Schritten einer einstellbaren Zahl von Stunden */
    private long hours(int days) {
        return days * settings.getLong("campaigns.stepHours");
    }

    private long insert(long userId, long buildingId, String kind, String state, int strength, int days, String text,
                        String reason, Source source) {
        Instant now = Sql.now();
        double boost = boosters.factor(userId, Kind.STAFF);
        Instant endsAt = now.plusMillis(Math.round(Duration.ofHours(hours(days)).toMillis() / boost));
        int planned = strength == 0 ? 0 : (int) Math.max(1, Math.round(strength * days
                * settings.getDouble("campaigns.membersPerDay") * boost * ThreadLocalRandom.current().nextDouble(0.7, 1.3)));
        long id = db.sql("""
                        INSERT INTO campaigns (user_id, building_id, kind, state, strength, days, description, reason,
                            rated_by, planned, started_at, ends_at, pace)
                        VALUES (:user, :building, :kind, :state, :strength, :days, :text, :reason, :source, :planned,
                            :start, :end, :pace) RETURNING id""")
                .param("user", userId).param("building", buildingId).param("kind", kind).param("state", state)
                .param("strength", strength).param("days", days).param("text", text).param("reason", reason)
                .param("source", source == null ? null : source.name()).param("planned", planned)
                .param("start", Sql.ts(now)).param("end", Sql.ts(endsAt)).param("pace", boost).query(Long.class).single();
        if (state.equals("RUNNING")) {
            jobs.schedule(STEP_JOB, id, new Running(id, userId, buildingId, planned, 0, 0, now, endsAt).next(0));
        }
        return id;
    }

    /** Ein Booster beginnt: Laufende Aktionen sind schneller fertig, und wer noch fehlt, kommt in größerer Zahl. Jede bekommt das nur einmal. */
    void applyBooster(long boosterId) {
        BoosterService.Booster booster = boosters.running(boosterId).orElse(null);
        if (booster == null) {
            return;
        }
        db.sql("SELECT id FROM campaigns WHERE state = 'RUNNING' AND user_id IN (:users) ORDER BY building_id").param("users", boosters.reached(booster))
                .query(Long.class).list().forEach(id -> tx.executeWithoutResult(status -> hurry(id)));
    }

    private void hurry(long id) {
        Building building = find(id).flatMap(c -> buildings.lock(c.buildingId())).orElse(null);
        Running campaign = building == null ? null : find(id).orElse(null);
        Instant now = Sql.now();
        if (campaign == null || !campaign.endsAt.isAfter(now)) {
            return;
        }
        double pace = boosters.factor(campaign.userId, Kind.STAFF);
        double gain = pace / db.sql("SELECT pace FROM campaigns WHERE id = :id").param("id", id).query(Double.class).single();
        if (gain <= 1) {
            return;
        }
        double left = Duration.between(now, campaign.endsAt).toMillis();
        double open = campaign.planned * left / Duration.between(campaign.startedAt, campaign.endsAt).toMillis();
        int planned = (int) Math.max(campaign.reported, Math.round(campaign.planned + open * (gain - 1)));
        // Der Beginn rückt so weit nach, dass bis jetzt gleich viele Leute fällig bleiben.
        Instant startedAt = now.minusMillis(Math.round(Duration.between(campaign.startedAt, now).toMillis() / (gain * gain)));
        Instant endsAt = now.plusMillis(Math.round(left / gain));
        db.sql("UPDATE campaigns SET planned = :planned, started_at = :start, ends_at = :end, pace = :pace WHERE id = :id")
                .param("planned", planned).param("start", Sql.ts(startedAt)).param("end", Sql.ts(endsAt)).param("pace", pace).param("id", id).update();
        jobs.schedule(STEP_JOB, id, new Running(id, campaign.userId, campaign.buildingId, planned, campaign.reported, campaign.joined,
                startedAt, endsAt).next(campaign.reported));
        events.publishEvent(new BuildingChanged(campaign.userId, campaign.buildingId));
    }

    @Component
    static class BoosterHandler implements JobHandler {

        private final CampaignService campaigns;

        BoosterHandler(CampaignService campaigns) {
            this.campaigns = campaigns;
        }

        @Override
        public String type() {
            return BoosterService.STAFF_JOB;
        }

        @Override
        public Instant run(long boosterId) {
            campaigns.applyBooster(boosterId);
            return null;
        }
    }

    @Override
    public String type() {
        return STEP_JOB;
    }

    @Override
    public Instant run(long campaignId) {
        return tx.execute(status -> {
            Building building = find(campaignId).flatMap(c -> buildings.lock(c.buildingId())).orElse(null);
            // Erst unter der Sperre der Wache gilt der Stand.
            Running campaign = building == null ? null : find(campaignId).orElse(null);
            if (campaign == null) {
                return null;
            }
            Instant now = Sql.now();
            int due = Math.max(campaign.reported, campaign.dueAt(now));
            int joined = campaign.joined + personnel.join(building, due - campaign.reported);
            boolean done = !now.isBefore(campaign.endsAt);
            db.sql("UPDATE campaigns SET reported = :reported, joined = :joined, state = :state WHERE id = :id")
                    .param("reported", due).param("joined", joined).param("state", done ? "DONE" : "RUNNING")
                    .param("id", campaignId).update();
            if (due > campaign.reported || done) {
                events.publishEvent(new BuildingChanged(campaign.userId, campaign.buildingId));
            }
            if (done) {
                events.publishEvent(new CampaignFinished(campaign.userId, campaign.buildingId, building.name(), joined,
                        due - joined));
                return null;
            }
            return campaign.next(due);
        });
    }

    private Optional<Running> find(long id) {
        return db.sql("SELECT * FROM campaigns WHERE id = :id AND state = 'RUNNING'").param("id", id)
                .query((rs, i) -> new Running(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("building_id"),
                        rs.getInt("planned"), rs.getInt("reported"), rs.getInt("joined"),
                        Sql.instant(rs, "started_at"), Sql.instant(rs, "ends_at"))).optional();
    }
}
