package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.quests.QuestCounter;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.social.SocialAccounts;
import de.leitstellelive.statistics.StatisticsService;
import de.leitstellelive.users.Role;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Social-Media-Accounts: unbegrenzt Geld, kein Verbund, keine Statistik, und Sitzungen, von denen das Original nichts merkt. */
class SocialAccountTest extends AdminFixtures {

    private static final String SESSION = "/api/v1/social/session";

    @Autowired
    private StatisticsService statistics;
    @Autowired
    private RankService ranks;
    @Autowired
    private SocialAccounts accounts;
    @Autowired
    private QuestCounter counter;

    private Response mark(Client admin, Client player, boolean social) {
        return put(admin, ADMIN + "/players/" + player.id + "/social", Map.of("social", social));
    }

    private Client social() {
        Client client = player();
        ok(mark(admin(Role.ADMIN), client, true));
        return client;
    }

    private JsonNode me(Client client) {
        Response response = client.get("/api/v1/me");
        ok(response);
        return response.body();
    }

    /** Alles, was in der Datenbank zu einem Konto gehört, außer dem Postfach. */
    private Map<String, List<String>> everything(long userId) {
        Map<String, List<String>> result = new TreeMap<>();
        result.put("users", db.sql("SELECT row_to_json(u)::text FROM users u WHERE id = :id").param("id", userId).query(String.class).list());
        db.sql("SELECT table_name FROM information_schema.columns WHERE column_name = 'user_id' AND table_schema = 'public' AND table_name <> 'inbox_messages'")
                .query(String.class).list().forEach(table -> result.put(table, db.sql("SELECT row_to_json(t)::text AS r FROM " + table
                        + " t WHERE user_id = :id ORDER BY 1").param("id", userId).query(String.class).list()));
        for (String table : List.of("dispatchers", "constructions", "building_graphics")) {
            result.put(table, db.sql("SELECT row_to_json(t)::text AS r FROM " + table + " t WHERE building_id IN (SELECT id FROM buildings WHERE user_id = :id) "
                    + "ORDER BY 1").param("id", userId).query(String.class).list());
        }
        return result;
    }

    /** Einsatz für die Kopie, sie hat keinen eigenen Browser. */
    private long missionOf(long copy) {
        Client stand = new Client();
        stand.id = copy;
        return mission(stand, 1, 900);
    }

    @Test
    void staffComesWithAnyTraining() {
        Client player = social();
        long station = station(player);
        String path = "/api/v1/buildings/" + station + "/personnel";
        long before = value("SELECT count(*) FROM personnel WHERE building_id = :id", station, Long.class);
        Response granted = player.post(path, Map.of("count", 3, "trainings", List.of("agt")));
        assertThat(granted.status()).as("%s", granted.body()).isEqualTo(204);
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id", station, Long.class)).isEqualTo(before + 3);
        assertThat(player.post(path, Map.of("count", 3, "trainings", List.of("gibtsnicht"))).status()).isEqualTo(400);
        assertThat(player.post(path, Map.of("count", 200, "trainings", List.of())).status()).as("kein Platz").isEqualTo(409);
        long someone = value("SELECT max(id) FROM personnel WHERE building_id = :id", station, Long.class);
        db.sql("UPDATE personnel SET trainings_json = '[]' WHERE id = :id").param("id", someone).update();
        assertThat(player.post("/api/v1/personnel/trainings", Map.of("training", "agt", "ids", List.of(someone))).body().get("count").asInt()).isEqualTo(1);

        Client normal = settled();
        assertThat(normal.post("/api/v1/buildings/" + home(normal) + "/personnel", Map.of("count", 1, "trainings", List.of())).status()).isEqualTo(403);
        assertThat(normal.post("/api/v1/personnel/trainings", Map.of("training", "agt", "ids", List.of(1))).status()).isEqualTo(403);
        assertThat(player.post("/api/v1/buildings/" + home(normal) + "/personnel", Map.of("count", 1, "trainings", List.of())).status()).as("fremde Wache")
                .isEqualTo(404);
    }

    @Test
    void moneyIsNeverSpentAndNeverEarned() {
        Client player = social();
        assertThat(me(player).get("social").asBoolean()).isTrue();
        long start = credits(player);
        long station = station(player);
        long vehicle = vehicle(player, station);
        for (int i = 0; i < 5; i++) {
            ok(player.build(BERLIN));
        }
        long mission = mission(player, 1, 900);
        ok(player.alarm(mission, vehicle));
        eventually().atMost(Duration.ofSeconds(60)).until(() -> missionState(mission).equals("DONE"));
        assertThat(credits(player)).isEqualTo(start);

        // Nichts davon steht in einer Statistik.
        assertThat(statistics.top(30)).noneMatch(r -> r.userId() == player.id);
        long counted = value("SELECT count(*) FROM users WHERE NOT social AND id <> :id", player.id, Long.class);
        assertThat(ranks.players().values().stream().mapToLong(Long::longValue).sum()).isEqualTo(counted);

        Client admin = admin(Role.ADMIN);
        assertThat(admin.post(ADMIN + "/players/" + player.id + "/money", Map.of("mode", "ADD", "amount", 5, "reason", "Test")).status()).isEqualTo(409);
        ok(mark(admin, player, false));
        assertThat(me(player).get("social").asBoolean()).isFalse();
        assertThat(credits(player)).isEqualTo(start);
        assertThat(player.get("/api/v1/social/accounts").status()).isEqualTo(403);
    }

    @Test
    void socialAccountsStayOutOfGlobalMissions() {
        Client admin = admin(Role.ADMIN);
        Client player = rich();
        long station = station(player);
        long vehicle = vehicle(player, station);
        long global = mission(player, 600, 700);
        db.sql("UPDATE missions SET global = true, major = true, special = 'EVENT' WHERE id = :id").param("id", global).update();
        ok(mark(admin, player, true));
        Response refused = player.post("/api/v1/missions/" + global + "/alarm", Map.of("vehicleIds", List.of(vehicle)));
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body().toString()).contains("Social-Media-Accounts");
        assertThat(player.post("/api/v1/missions/" + global + "/reports", Map.of("text", "Hallo")).status()).isEqualTo(409);
        ok(mark(admin, player, false));
        ok(player.post("/api/v1/missions/" + global + "/alarm", Map.of("vehicleIds", List.of(vehicle))));
        db.sql("UPDATE missions SET global = false, major = false, special = NULL WHERE id = :id").param("id", global).update();
    }

    @Test
    void socialAccountsBelongToNoAlliance() {
        List<Client> members = alliance(2);
        Client admin = admin(Role.ADMIN);
        assertThat(mark(admin, members.get(0), true).status()).isEqualTo(409);
        ok(mark(admin, members.get(1), true));
        assertThat(allianceOf(members.get(1))).isZero();
        assertThat(found(members.get(1), allianceName(), tag()).status()).isEqualTo(409);
        assertThat(apply(members.get(1), allianceOf(members.get(0))).status()).isEqualTo(409);
        assertThat(invite(members.get(0), members.get(1).name).status()).isEqualTo(409);
        assertThat(put(members.get(0), ADMIN + "/players/" + members.get(0).id + "/social", Map.of("social", true)).status()).isEqualTo(404);
    }

    @Test
    void aSessionLeavesTheOriginalUntouched() {
        Client source = settled();
        ok(put(source, "/api/v1/me/speed", Map.of("speed", 0)));
        long home = home(source);
        long engine = vehicle(source, home);
        long busy = vehicle(source, home);
        long own = mission(source, 600, 700);
        ok(source.alarm(own, busy));
        Client social = social();
        long ownStation = station(social);
        long balance = credits(social);
        eventually().until(() -> value("SELECT status FROM vehicles WHERE id = :id", busy, Integer.class) == 4);
        // Die Missionen entstehen erst mit dem ersten Zählen, das nebenbei läuft.
        counter.flush();
        Map<String, List<String>> before = everything(source.id);

        assertThat(source.post(SESSION, Map.of("userId", social.id)).status()).isEqualTo(403);
        assertThat(social.get("/api/v1/social/accounts?q=" + source.name).body().get(0).get("id").asLong()).isEqualTo(source.id);
        Response open = social.post(SESSION, Map.of("userId", source.id));
        ok(open);
        long copy = open.body().get("id").asLong();
        assertThat(copy).isNotIn(source.id, social.id);
        assertThat(open.body().get("name").asText()).isEqualTo(source.name);
        assertThat(open.body().at("/session/name").asText()).isEqualTo(source.name);

        // Kopiert ist alles auf der Wache, auch was beim Original gerade im Einsatz ist. Die eigenen Wachen sind solange nicht da.
        JsonNode state = social.get("/api/v1/state").body();
        assertThat(state.at("/buildings").size()).isEqualTo(value("SELECT count(*) FROM buildings WHERE user_id = :id", source.id, Integer.class));
        assertThat(state.at("/missions").size()).isZero();
        assertThat(state.at("/buildings").toString()).doesNotContain("\"id\":" + ownStation + ",");
        List<Long> fleet = db.sql("SELECT id FROM vehicles WHERE user_id = :id ORDER BY id").param("id", copy).query(Long.class).list();
        assertThat(fleet).hasSize(value("SELECT count(*) FROM vehicles WHERE user_id = :id", source.id, Integer.class)).doesNotContain(engine, busy);
        assertThat(value("SELECT count(*) FROM vehicles WHERE user_id = :id AND status = 2 AND crew > 0", copy, Integer.class)).isEqualTo(fleet.size());
        assertThat(value("SELECT count(*) FROM personnel WHERE user_id = :id", copy, Long.class))
                .isEqualTo(value("SELECT count(*) FROM personnel WHERE user_id = :id", source.id, Long.class));
        assertThat(value("SELECT count(*) FROM inbox_messages WHERE user_id = :id AND text LIKE '%Kopie%'", source.id, Long.class)).isEqualTo(1);

        long mission = missionOf(copy);
        ok(social.alarm(mission, fleet.get(0)));
        eventually().atMost(Duration.ofSeconds(60)).until(() -> missionState(mission).equals("DONE"));
        assertThat(social.alarm(own, fleet.get(1)).status()).isEqualTo(404);
        assertThat(social.alarm(mission, engine).status()).isNotEqualTo(200);
        ok(social.build(BERLIN));
        ok(put(social, "/api/v1/me/speed", Map.of("speed", 1)));
        assertThat(social.post("/api/v1/chat", Map.of("text", "Hallo")).status()).isEqualTo(409);
        assertThat(social.post("/api/v1/rewards/daily/claim", null).status()).isEqualTo(409);
        assertThat(social.post("/api/v1/buildings/" + home + "/vehicles", Map.of("typeId", 1)).status()).isGreaterThanOrEqualTo(400);
        Client admin = admin(Role.ADMIN);
        assertThat(admin.get(ADMIN + "/players?q=" + copy).body()).noneMatch(r -> r.get("id").asLong() == copy);

        Response end = delete(social, SESSION);
        ok(end);
        assertThat(end.body().get("id").asLong()).isEqualTo(social.id);
        assertThat(end.body().has("session")).isFalse();
        assertThat(credits(social)).isEqualTo(balance);
        assertThat(value("SELECT count(*) FROM users WHERE id = :id", copy, Long.class)).isZero();
        assertThat(everything(copy).values()).allMatch(List::isEmpty);
        assertThat(social.get("/api/v1/state").body().at("/buildings").size()).isEqualTo(1);

        Map<String, List<String>> after = everything(source.id);
        before.forEach((table, rows) -> assertThat(after.get(table)).as(table).isEqualTo(rows));
    }

    /** Was die Kopie belegt, darf dem Original nicht fehlen. */
    @Test
    void theCopyTakesNothingAwayFromOthers() {
        Client source = settled();
        long engine = vehicle(source, home(source));
        db.sql("UPDATE vehicles SET callsign = 'Heros Kopietest ' || id WHERE id = :id").param("id", engine).update();
        String name = "Heros Kopietest " + engine;
        java.util.UUID image = db.sql("INSERT INTO graphic_images (user_id, kind, name, media_type, width, height, bytes, data) "
                + "VALUES (:user, 'ICON', 'x', 'image/png', 1, 1, 1, '\\x00') RETURNING id").param("user", source.id).query(java.util.UUID.class).single();
        db.sql("INSERT INTO building_graphics (building_id, icon_id) VALUES (:home, :image) ON CONFLICT (building_id) DO UPDATE SET icon_id = excluded.icon_id")
                .param("home", home(source)).param("image", image).update();
        Client social = social();
        ok(social.post(SESSION, Map.of("userId", source.id)));

        ok(source.send("PATCH", "/api/v1/vehicles/" + engine, Map.of("callsign", "Kurz anders"), true));
        ok(source.send("PATCH", "/api/v1/vehicles/" + engine, Map.of("callsign", name), true));
        db.sql("DELETE FROM building_graphics WHERE building_id = :home").param("home", home(source)).update();
        ok(delete(source, "/api/v1/graphics/images/" + image));

        // Eine globale Lage lesen alle mit, dort schreibt die Kopie nichts hinein.
        long global = mission(source, 600, 700);
        db.sql("UPDATE missions SET global = true, major = true, special = 'EVENT' WHERE id = :id").param("id", global).update();
        assertThat(social.post("/api/v1/missions/" + global + "/reports", Map.of("text", "Hallo")).status()).isEqualTo(409);
        db.sql("UPDATE missions SET global = false, major = false, special = NULL WHERE id = :id").param("id", global).update();
    }

    @Test
    void anExpiredSessionReturnsToTheOwnAccount() {
        Client source = settled();
        Client social = social();
        ok(social.post(SESSION, Map.of("userId", source.id)));
        db.sql("UPDATE users SET session_until = now() - interval '1 minute' WHERE session_owner_id = :id").param("id", social.id).update();
        accounts.sweep();
        // Ein Klick im noch offenen Fenster der Kopie baut nicht im eigenen Account.
        assertThat(social.build(BERLIN).status()).isEqualTo(409);
        assertThat(value("SELECT count(*) FROM buildings WHERE user_id = :id", social.id, Long.class)).isZero();
        assertThat(me(social).get("id").asLong()).isEqualTo(social.id);

        // Wer kein Social-Media-Account mehr ist, verliert auch die laufende Sitzung.
        ok(social.post(SESSION, Map.of("userId", source.id)));
        ok(mark(admin(Role.ADMIN), social, false));
        assertThat(me(social).get("id").asLong()).isEqualTo(social.id);
        assertThat(value("SELECT count(*) FROM users WHERE session_owner_id = :id", social.id, Long.class)).isZero();
    }
}
