package de.leitstellelive.missions;

import static de.leitstellelive.core.Sql.ts;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.CrewCallChanged;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.VehicleArrived;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.CrewVoice.Facts;
import de.leitstellelive.missions.CrewVoice.Kind;
import de.leitstellelive.missions.CrewVoice.Rating;
import de.leitstellelive.missions.CrewVoice.Reply;
import de.leitstellelive.missions.CrewVoice.Turn;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Einzelruf: Bei einer schwierigen Lage ruft in seltenen Fällen eine Besatzung die Leitstelle an und fragt nach, wo die
 * nachgeforderten Kräfte bleiben. Der Spieler antwortet frei. Ob die Auskunft stimmt, entscheidet der wirkliche Stand des
 * Einsatzes, für eine richtige gibt es Credits.
 */
@Service
public class CrewCalls {

    static final String JOB = "mission.crewcall";
    static final String END = "mission.crewcall.end";
    private static final int MIN_SECONDS = 45;
    private static final int MAX_SECONDS = 120;
    /** Kommen die Kräfte ohnehin gleich, fragt niemand nach. */
    private static final int PATIENCE_SECONDS = 120;
    private static final Duration RINGING = Duration.ofSeconds(75);
    private static final Duration TALKING = Duration.ofMinutes(5);
    private static final Duration PRESENT = Duration.ofMinutes(3);
    private static final TypeReference<List<Turn>> TURNS = new TypeReference<>() {
    };

    public enum CallState { RINGING, ACTIVE, DONE, MISSED }

    /**
     * @param opening Frage der Besatzung, leer, solange es klingelt
     * @param options Vorschläge für eine Auskunft, nicht alle stimmen
     * @param rating  erst nach dem Gespräch
     */
    public record View(long id, long missionId, long vehicleId, String callsign, String keyword, CallState state, String opening,
                       List<Turn> talk, List<String> options, Rating rating, long bonus, Instant createdAt) {
    }

    private record Row(long id, long userId, long missionId, long vehicleId, String callsign, Kind kind, String subject, String opening,
                       List<Turn> talk, CallState state, Rating rating, Instant createdAt) {
    }

    private final JdbcClient db;
    private final Json json;
    private final MissionService service;
    private final MissionRepository missions;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final SituationReports reports;
    private final CrewVoice voice;
    private final TextFilter filter;
    private final EconomyService economy;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    CrewCalls(JdbcClient db, Json json, MissionService service, MissionRepository missions, VehicleRepository vehicles, Catalog catalog,
              SituationReports reports, CrewVoice voice, TextFilter filter, EconomyService economy, GameSettings settings, JobService jobs,
              ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.service = service;
        this.missions = missions;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.reports = reports;
        this.voice = voice;
        this.filter = filter;
        this.economy = economy;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Läuft in der Transaktion der Ankunft. */
    @EventListener
    void arrived(VehicleArrived event) {
        if (settings.getBoolean("feature.crewCalls")) {
            jobs.scheduleUnique(JOB, event.vehicleId(), Instant.now().plusSeconds(
                    ThreadLocalRandom.current().nextLong(MIN_SECONDS, MAX_SECONDS + 1)));
        }
    }

    /** Ruft dieses Fahrzeug an? Nur selten, nur wenn wirklich etwas fehlt und der Spieler gerade da ist. */
    @Transactional
    public void consider(long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).orElse(null);
        if (vehicle == null || vehicle.status() != 4 || vehicle.missionId() == null || !settings.getBoolean("feature.crewCalls")
                || ThreadLocalRandom.current().nextDouble() >= settings.getDouble("crewCalls.share")) {
            return;
        }
        Mission mission = missions.lock(vehicle.missionId()).orElse(null);
        if (mission == null || mission.state() != State.OPEN || mission.global() || mission.major() || mission.userId() != vehicle.userId()
                || mission.dispatcher() != null) {
            return;
        }
        long userId = vehicle.userId();
        Instant now = Sql.now();
        // Sperrt das Konto, damit nie zwei Besatzungen zugleich anrufen.
        boolean present = db.sql("SELECT last_seen >= :since AND coalesce(settings_json ->> 'tutorial', 'false') <> 'true' FROM users WHERE id = :id "
                + "FOR NO KEY UPDATE").param("since", ts(now.minus(PRESENT))).param("id", userId).query((rs, i) -> rs.getBoolean(1)).single();
        if (!present || db.sql("SELECT EXISTS (SELECT 1 FROM crew_calls WHERE user_id = :user AND (mission_id = :mission "
                        + "OR created_at > :pause OR state IN ('RINGING', 'ACTIVE')))").param("user", userId).param("mission", mission.id())
                .param("pause", ts(now.minus(Duration.ofMinutes(settings.getLong("crewCalls.pauseMinutes"))))).query(Boolean.class).single()) {
            return;
        }
        question(mission.id(), now).ifPresent(q -> reports.speaker(userId, mission.id()).ifPresent(speaker -> {
            String opening = settings.text(q.kind == Kind.ARRIVAL ? "texts.crew.arrival" : "texts.crew.missing")
                    .replace("{rufname}", speaker.callsign()).replace("{ort}", mission.address()).replace("{kräfte}", q.subject);
            long id = db.sql("INSERT INTO crew_calls (user_id, mission_id, vehicle_id, kind, subject, opening, created_at, expires_at) "
                            + "VALUES (:user, :mission, :vehicle, :kind, :subject, :opening, :now, :until) RETURNING id")
                    .param("user", userId).param("mission", mission.id()).param("vehicle", speaker.id()).param("kind", q.kind.name())
                    .param("subject", q.subject).param("opening", opening).param("now", ts(now)).param("until", ts(now.plus(RINGING)))
                    .query(Long.class).single();
            jobs.scheduleUnique(END, id, now.plus(RINGING));
            events.publishEvent(new CrewCallChanged(userId, id));
        }));
    }

    private record Question(Kind kind, String subject) {
    }

    private record Need(String subject, Long seconds) {
    }

    /** Alles, was noch fehlt, mit der Zeit, bis es da ist. {@code null}, wenn dafür niemand unterwegs ist. */
    private List<Need> needs(long missionId, Instant now) {
        MissionView view = service.fullView(missionId).orElse(null);
        if (view == null) {
            return List.of();
        }
        List<Vehicle> enroute = enroute(missionId);
        List<Need> result = new ArrayList<>();
        for (int i = 0; i < view.requirements().size(); i++) {
            RequirementRule.Status here = view.requirements().get(i);
            if (here.missing() == 0) {
                continue;
            }
            boolean covered = i < view.withEnroute().size() && view.withEnroute().get(i).missing() == 0;
            List<Long> types = i < view.helpfulTypes().size() ? view.helpfulTypes().get(i) : List.of();
            Long seconds = covered ? enroute.stream().filter(v -> types.isEmpty() || types.contains(v.typeId()))
                    .map(v -> Math.max(0, Duration.between(now, v.arriveAt()).toSeconds())).max(Long::compare).orElse(null) : null;
            result.add(new Need(here.missing() + " " + here.label(), seconds));
        }
        return result;
    }

    private List<Vehicle> enroute(long missionId) {
        return vehicles.ofMission(missionId).stream().filter(v -> !v.atScene() && v.arriveAt() != null).toList();
    }

    private Optional<Question> question(long missionId, Instant now) {
        List<Need> needs = needs(missionId, now);
        Optional<Question> nobody = needs.stream().filter(n -> n.seconds == null).findFirst().map(n -> new Question(Kind.MISSING, n.subject));
        return nobody.isPresent() ? nobody : needs.stream().filter(n -> n.seconds >= PATIENCE_SECONDS).findFirst()
                .map(n -> new Question(Kind.ARRIVAL, n.subject));
    }

    private Facts facts(Row call, Mission mission) {
        Instant now = Sql.now();
        List<Need> needs = needs(call.missionId, now);
        // Die Zahl davor ändert sich, sobald die ersten eintreffen, und mit ihr Ein- und Mehrzahl.
        String wanted = singular(call.subject);
        Need need = needs.stream().filter(n -> singular(n.subject).equals(wanted)).findFirst().orElse(null);
        Map<String, Long> coming = new LinkedHashMap<>();
        enroute(call.missionId).forEach(v -> coming.put(v.callsign() + " (" + catalog.vehicleType(v.typeId()).shortName() + ")",
                minutes(Duration.between(now, v.arriveAt()).toSeconds())));
        return new Facts(call.kind, call.callsign, mission.keyword(), mission.address(), call.subject,
                need == null || need.seconds == null ? null : minutes(need.seconds), coming, needs.stream().map(Need::subject).toList(),
                need == null);
    }

    private static String label(String subject) {
        return subject.replaceFirst("^\\d+ ", "");
    }

    private String singular(String subject) {
        String label = label(subject);
        return catalog.roles().stream().filter(r -> r.label().equals(label) || r.labelPlural().equals(label)).findFirst()
                .map(Catalog.VehicleRole::label).orElse(label);
    }

    private static long minutes(long seconds) {
        return Math.max(1, Math.round(seconds / 60.0));
    }

    /** Offener Anruf des Spielers oder {@code null}. */
    public View open(long userId) {
        return db.sql(SELECT + "WHERE c.user_id = :user AND c.state IN ('RINGING', 'ACTIVE') ORDER BY c.id DESC LIMIT 1").param("user", userId)
                .query(this::map).optional().map(this::toView).orElse(null);
    }

    public Optional<View> find(long id) {
        return row(id, "").map(this::toView);
    }

    /** Was die Besatzung zu Beginn ({@code line} 0) oder auf die so vielte Auskunft gesagt hat. */
    public Spoken spoken(long userId, long id, int line) {
        Row call = row(id, "").filter(c -> c.userId == userId && c.state != CallState.RINGING).orElseThrow(CrewCalls::notFound);
        if (line < 0 || line > call.talk.size()) {
            throw notFound();
        }
        return new Spoken(call.vehicleId, line == 0 ? call.opening : call.talk.get(line - 1).reply());
    }

    /** @param vehicleId damit ein Fahrzeug immer die gleiche Stimme hat */
    public record Spoken(long vehicleId, String text) {
    }

    /** Hebt ab. */
    public View answer(long userId, long id) {
        tx.executeWithoutResult(status -> {
            Row call = lock(userId, id);
            if (call.state == CallState.RINGING) {
                Instant until = Sql.now().plus(TALKING);
                db.sql("UPDATE crew_calls SET state = 'ACTIVE', expires_at = :until WHERE id = :id").param("until", ts(until)).param("id", id).update();
                events.publishEvent(new CrewCallChanged(userId, id));
            }
        });
        return find(id).orElseThrow();
    }

    /** Eine Auskunft in eigenen Worten. Die Antwort entsteht außerhalb der Transaktion. */
    public View say(long userId, long id, String text) {
        String said = filter.mask(text.trim().replaceAll("\\p{Cntrl}+", " "));
        Row call = row(id, "").filter(c -> c.userId == userId).orElseThrow(CrewCalls::notFound);
        requireActive(call);
        Mission mission = missions.find(call.missionId).orElseThrow(CrewCalls::notFound);
        Reply reply = voice.reply(facts(call, mission), call.opening, call.talk, said);
        tx.executeWithoutResult(status -> {
            // Reihenfolge der Sperren wie überall: erst der Einsatz.
            Mission locked = missions.lock(call.missionId).orElseThrow(CrewCalls::notFound);
            Row current = lock(userId, id);
            requireActive(current);
            if (current.talk.size() != call.talk.size()) {
                throw ApiException.conflict("Einer nach dem anderen, die Besatzung antwortet noch.");
            }
            List<Turn> talk = new ArrayList<>(current.talk);
            talk.add(new Turn(said, reply.text()));
            boolean last = talk.size() >= settings.getLong("crewCalls.maxTurns");
            boolean end = reply.end() || last;
            Rating rating = end ? reply.rating() == null ? Rating.VAGUE : reply.rating() : null;
            db.sql("UPDATE crew_calls SET talk_json = :talk::jsonb, state = :state, rating = :rating, expires_at = :until WHERE id = :id")
                    .param("talk", json.write(talk)).param("state", (end ? CallState.DONE : CallState.ACTIVE).name())
                    .param("rating", rating == null ? null : rating.name(), java.sql.Types.VARCHAR)
                    .param("until", ts(Sql.now().plus(TALKING))).param("id", id).update();
            if (end) {
                finish(locked, current, rating);
            }
            events.publishEvent(new CrewCallChanged(userId, id));
        });
        return find(id).orElseThrow();
    }

    /** Legt auf. Ohne Auskunft bleibt die Frage offen. */
    @Transactional
    public void hangUp(long userId, long id) {
        long missionId = row(id, "").filter(c -> c.userId == userId).orElseThrow(CrewCalls::notFound).missionId;
        Mission mission = missions.lock(missionId).orElseThrow(CrewCalls::notFound);
        close(mission, lock(userId, id));
    }

    private void close(Mission mission, Row call) {
        if (call.state != CallState.RINGING && call.state != CallState.ACTIVE) {
            return;
        }
        db.sql("UPDATE crew_calls SET state = 'MISSED' WHERE id = :id").param("id", call.id).update();
        note(mission, call.callsign + ": Einzelruf an die Leitstelle blieb ohne Auskunft (" + call.subject + ").");
        events.publishEvent(new CrewCallChanged(call.userId, call.id));
    }

    private void finish(Mission mission, Row call, Rating rating) {
        note(mission, call.callsign + ": Einzelruf mit der Leitstelle, Nachfrage zu " + call.subject + switch (rating) {
            case RIGHT -> ", geklärt.";
            case VAGUE -> ", ohne klare Auskunft.";
            case WRONG -> ", Auskunft passte nicht zur Lage.";
        });
        long bonus = settings.getLong("crewCalls.bonus");
        if (rating == Rating.RIGHT && bonus > 0) {
            economy.book(call.userId, bonus, "Einzelruf geklärt: " + mission.keyword(), "crewcall", call.id);
        }
    }

    private void note(Mission mission, String text) {
        if (mission.state() == State.OPEN) {
            missions.addReport(mission.id(), null, text, Sql.now());
            missions.touch(mission.id());
            events.publishEvent(new MissionUpdated(mission.userId(), mission.id()));
        }
    }

    /** @return wann noch einmal nachzusehen ist */
    @Transactional
    public Instant expire(long id) {
        Row seen = row(id, "").orElse(null);
        Mission mission = seen == null ? null : missions.lock(seen.missionId).orElse(null);
        Row call = mission == null ? null : row(id, " FOR UPDATE OF c").orElse(null);
        if (call == null || call.state == CallState.DONE || call.state == CallState.MISSED) {
            return null;
        }
        Instant until = db.sql("SELECT expires_at FROM crew_calls WHERE id = :id").param("id", id)
                .query((rs, i) -> Sql.instant(rs, "expires_at")).single();
        if (until.isAfter(Sql.now()) && mission.state() == State.OPEN) {
            return until;
        }
        close(mission, call);
        return null;
    }

    private static void requireActive(Row call) {
        if (call.state != CallState.ACTIVE) {
            throw ApiException.conflict(call.state == CallState.RINGING ? "Hebe zuerst ab." : "Das Gespräch ist schon beendet.");
        }
    }

    private Row lock(long userId, long id) {
        return row(id, " FOR UPDATE OF c").filter(c -> c.userId == userId).orElseThrow(CrewCalls::notFound);
    }

    private static ApiException notFound() {
        return ApiException.notFound("Diesen Anruf gibt es nicht mehr.");
    }

    private static final String SELECT = "SELECT c.*, v.callsign FROM crew_calls c JOIN vehicles v ON v.id = c.vehicle_id ";

    private Optional<Row> row(long id, String lock) {
        return db.sql(SELECT + "WHERE c.id = :id" + lock).param("id", id).query(this::map).optional();
    }

    private Row map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        String rating = rs.getString("rating");
        return new Row(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("mission_id"), rs.getLong("vehicle_id"), rs.getString("callsign"),
                Kind.valueOf(rs.getString("kind")), rs.getString("subject"), rs.getString("opening"), json.read(rs.getString("talk_json"), TURNS),
                CallState.valueOf(rs.getString("state")), rating == null ? null : Rating.valueOf(rating), Sql.instant(rs, "created_at"));
    }

    private View toView(Row call) {
        Mission mission = missions.find(call.missionId).orElseThrow();
        return new View(call.id, call.missionId, call.vehicleId, call.callsign, mission.keyword(), call.state,
                call.state == CallState.RINGING ? "" : call.opening, call.talk,
                call.state == CallState.ACTIVE ? options(call, facts(call, mission)) : List.of(), call.rating,
                call.rating == Rating.RIGHT ? settings.getLong("crewCalls.bonus") : 0, call.createdAt);
    }

    /** Eine Auskunft stimmt, eine nicht, eine weicht aus. Die Reihenfolge wechselt von Anruf zu Anruf. */
    private static List<String> options(Row call, Facts f) {
        String what = label(call.subject);
        List<String> list = new ArrayList<>();
        if (f.settled()) {
            list.add(what + ": Die müssten inzwischen bei Ihnen sein.");
            list.add(what + ": Das dauert noch etwa 15 Minuten.");
        } else if (f.minutes() != null) {
            long wrong = f.minutes() > 12 ? f.minutes() / 3 : f.minutes() + 9;
            list.add(what + ": unterwegs, noch etwa " + f.minutes() + (f.minutes() == 1 ? " Minute." : " Minuten."));
            list.add(what + ": unterwegs, noch etwa " + wrong + " Minuten.");
        } else {
            list.add(what + ": noch nicht unterwegs, ich alarmiere sofort nach.");
            list.add(what + ": unterwegs, noch etwa 5 Minuten.");
        }
        list.add("Das weiß ich gerade nicht, ich melde mich wieder.");
        java.util.Collections.rotate(list, (int) (call.id % list.size()));
        return List.copyOf(list);
    }

    @Component
    static class CallHandler implements JobHandler {

        private final CrewCalls calls;

        CallHandler(CrewCalls calls) {
            this.calls = calls;
        }

        @Override
        public String type() {
            return JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            calls.consider(vehicleId);
            return null;
        }
    }

    @Component
    static class EndHandler implements JobHandler {

        private final CrewCalls calls;

        EndHandler(CrewCalls calls) {
            this.calls = calls;
        }

        @Override
        public String type() {
            return END;
        }

        @Override
        public Instant run(long id) {
            return calls.expire(id);
        }
    }
}
