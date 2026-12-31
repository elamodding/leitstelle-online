package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.alliances.AllianceEventStore;
import de.leitstellelive.insights.Insights;
import de.leitstellelive.insights.Insights.Topic;
import de.leitstellelive.insights.Report.Figure;
import de.leitstellelive.medals.MedalService;
import de.leitstellelive.statistics.AllianceDashboard;
import de.leitstellelive.system.Archive;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/** Löschen alter Einsätze und Buchungen, ohne dass sich Zahlen oder Preise ändern. */
class ArchiveTest extends AllianceFixtures {

    @Autowired
    Archive archive;
    @Autowired
    MedalService medals;
    @Autowired
    AllianceEventStore events;
    @Autowired
    Insights insights;

    @Autowired
    AllianceDashboard dashboard;

    @AfterEach
    void restore() {
        settings.set("archive.months", 12);
    }

    /** Einsatz, der vor so vielen Tagen um diese Uhrzeit beendet wurde, mit Bezahlung. */
    private long ended(Client owner, int days, int hour, String extra) {
        long id = mission(owner, 60, 100);
        db.sql("UPDATE missions SET created_at = :at::timestamptz - interval '1 hour', finished_at = :at::timestamptz" + (extra.contains("state =") ? "" : ", state = 'DONE'") + extra + " WHERE id = :id")
                .param("at", LocalDate.now().minusDays(days) + " " + hour + ":30 Europe/Berlin").param("id", id).update();
        book(owner, days, 100, "mission", id);
        return id;
    }

    private long book(Client player, int days, long amount, String type, Long ref) {
        return db.sql("INSERT INTO transactions (user_id, amount, balance_after, reason, ref_type, ref_id, created_at) VALUES (:user, :amount, 0, 'Alt', :type, :ref, now() - make_interval(days => :days)) RETURNING id")
                .param("user", player.id).param("amount", amount).param("type", type, java.sql.Types.VARCHAR).param("ref", ref, java.sql.Types.BIGINT).param("days", days).query(Long.class).single();
    }

    private void helped(long mission, Client helper, long vehicle) {
        db.sql("INSERT INTO mission_vehicles (mission_id, vehicle_id, user_id, state, alarmed_at, arrive_at, released_at) VALUES (:m, :v, :u, 'RELEASED', now() - interval '500 days', now() - interval '500 days', now() - interval '499 days')")
                .param("m", mission).param("v", vehicle).param("u", helper.id).update();
    }

    private boolean exists(String table, long id) {
        return value("SELECT EXISTS (SELECT 1 FROM " + table + " WHERE id = :id)", id, Boolean.class);
    }

    private Map<String, Long> progress(Client player) {
        return medals.progress(player.id).stream().collect(Collectors.toMap(p -> p.medal().key(), MedalService.Progress::value));
    }

    private JsonNode career(Client player) {
        return player.get("/api/v1/statistics/activity?days=30").body().get("career");
    }

    @Test
    void oldMissionsAndBookingsGoButNoFigureChanges() {
        List<Client> team = alliance(2);
        Client player = team.get(0);
        Client friend = team.get(1);
        long station = station(player);
        long vehicle = vehicle(player, station);
        long engine = vehicle(friend, station(friend));
        long alliance = value("SELECT alliance_id FROM alliance_members WHERE user_id = :id", player.id, Long.class);
        long event = events.insert(alliance, player.id, false, "Fest", 52, 13, 1000, 0, java.time.Instant.now().minusSeconds(3600), java.time.Instant.now().minusSeconds(60));
        String shared = ", alliance_id = " + alliance;

        long first = ended(player, 500, 23, shared);
        ended(player, 500, 12, "");
        ended(player, 501, 3, ", call_correct = true, guard = true");
        ended(player, 502, 12, ", special = 'TEST'");
        ended(player, 503, 12, ", state = 'EXPIRED'");
        ended(player, 504, 12, ", major = true" + shared);
        ended(player, 505, 12, ", major = true, alliance_event_id = " + event + shared);
        for (long id : db.sql("SELECT id FROM missions WHERE user_id = :id").param("id", player.id).query(Long.class).list()) {
            helped(id, friend, engine);
        }
        db.sql("INSERT INTO mission_persons (mission_id, user_id, kind, name, role, state, treatment_ms, remaining_ms, needs_transport) SELECT :id, :user, k, 'Test', 'RTW', 'DONE', 0, 0, false FROM unnest(ARRAY['PATIENT', 'PATIENT', 'PRISONER']) k")
                .param("id", first).param("user", player.id).update();
        long recent = ended(player, 20, 12, shared);
        long inUse = ended(player, 510, 12, "");
        db.sql("UPDATE vehicles SET current_mission_id = :m WHERE id = :v").param("m", inUse).param("v", vehicle).update();
        long quest = book(player, 500, 50, "quest", 1L);
        long start = book(player, 500, 1000, null, null);
        // Gekaufte Wache und gekauftes Fahrzeug, als wäre auch das lange her.
        db.sql("UPDATE transactions SET created_at = created_at - interval '500 days' WHERE user_id = :id AND ref_type IN ('building', 'vehicle')").param("id", player.id).update();

        Map<String, Long> before = progress(player);
        Map<String, Long> friendBefore = progress(friend);
        JsonNode career = career(player);
        JsonNode card = friend.get("/api/v1/players/" + player.id).body().get("missions");
        JsonNode board = player.get("/api/v1/alliance/overview").body();
        AllianceEventStore.Counts counts = events.counts(event);
        JsonNode demolition = player.get("/api/v1/buildings/" + station + "/demolition").body();
        long credits = value("SELECT credits FROM users WHERE id = :id", player.id, Long.class);
        assertThat(before).containsEntry("nights-1", 2L).containsEntry("patients-1", 2L).containsEntry("prisoners-1", 1L);
        assertThat(counts.done()).isEqualTo(1);

        settings.set("archive.months", 0);
        archive.run();
        assertThat(exists("missions", first)).as("0 schaltet es ab").isTrue();
        settings.set("archive.months", 12);
        archive.run();
        archive.run();

        assertThat(exists("missions", first)).isFalse();
        assertThat(exists("missions", recent)).isTrue();
        assertThat(exists("missions", inUse)).as("steht noch bei einem Fahrzeug").isTrue();
        assertThat(exists("transactions", quest)).isFalse();
        assertThat(exists("transactions", start)).isFalse();
        assertThat(value("SELECT count(*) FROM transactions WHERE user_id = :id AND ref_type = 'vehicle'", player.id, Long.class)).as("Kaufpreis bleibt").isPositive();
        assertThat(progress(player)).isEqualTo(before);
        assertThat(progress(friend)).isEqualTo(friendBefore);
        assertThat(career(player)).isEqualTo(career);
        assertThat(friend.get("/api/v1/players/" + player.id).body().get("missions")).isEqualTo(card);
        ((Map<?, ?>) ReflectionTestUtils.getField(dashboard, "totals")).clear();
        JsonNode overview = player.get("/api/v1/alliance/overview").body();
        assertThat(overview.get("missions").asInt()).isEqualTo(board.get("missions").asInt()).isPositive();
        assertThat(overview.get("majors").asInt()).isEqualTo(board.get("majors").asInt()).isPositive();
        assertThat(events.counts(event)).isEqualTo(counts);
        assertThat(player.get("/api/v1/buildings/" + station + "/demolition").body()).isEqualTo(demolition);
        assertThat(value("SELECT credits FROM users WHERE id = :id", player.id, Long.class)).isEqualTo(credits);
    }

    @Test
    void teamStatisticsSayWhereOldEntriesAreMissing() {
        Figure year = insights.report(Topic.ECONOMY, 365, true).orElseThrow().figures().stream().filter(f -> f.label().equals("Buchungen")).findFirst().orElseThrow();
        assertThat(year.before()).as("das Jahr davor fehlt").isNull();
        assertThat(year.note()).isNull();
        Figure two = insights.report(Topic.ECONOMY, 730, true).orElseThrow().figures().stream().filter(f -> f.label().equals("Buchungen")).findFirst().orElseThrow();
        assertThat(two.note()).isEqualTo("ältere sind gelöscht");
        assertThat(insights.report(Topic.ECONOMY, 30, true).orElseThrow().figures()).filteredOn(f -> f.label().equals("Buchungen")).extracting(Figure::before).doesNotContainNull();
    }
}
