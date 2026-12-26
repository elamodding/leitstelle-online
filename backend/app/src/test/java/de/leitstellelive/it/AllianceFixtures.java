package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;

/** Verbünde mit Mitgliedern, Rängen, Kasse und freigegebenen Einsätzen. */
abstract class AllianceFixtures extends StaffFixtures {

    static final Map<String, String> RANKS = Map.of("LEADER", "Leitung", "CO_LEADER", "Co-Leitung", "TRAINING", "Ausbildung",
            "FINANCE", "Finanzen", "MODERATION", "Moderation", "MEMBER", "Mitglied");

    static final String THREE_LF = "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":3}]";

    @AfterEach
    void restoreAllianceSettings() {
        settings.set("alliance.maxMembers", 50);
        settings.set("alliance.majorMinMembers", 2);
        settings.set("alliance.majorCooldownMinutes", 240);
    }

    /** Spieler mit viel Geld und einer Feuerwache, ohne die Gründen und Spenden nicht erlaubt sind. */
    Client settled() {
        calm();
        Client client = rich();
        station(client);
        return client;
    }

    /** Setzt die Anfragebegrenzungen zurück, ein Test legt mehr Konten an als eine Adresse pro Stunde darf. */
    void calm() {
        redis.delete(redis.keys("leitstelle:rate:*"));
    }

    long home(Client client) {
        return value("SELECT id FROM buildings WHERE user_id = :id ORDER BY id LIMIT 1", client.id, Long.class);
    }

    static String allianceName() {
        return "Verbund " + uniqueName().substring(1, 13);
    }

    static String tag() {
        return uniqueName().substring(1, 7);
    }

    Response found(Client client, String name, String tag) {
        return client.post("/api/v1/alliances", Map.of("name", name, "tag", tag, "description", "Test"));
    }

    /** Gründet einen Verbund mit diesem Spieler als Leitung. */
    long found(Client client) {
        Response response = found(client, allianceName(), tag());
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body().get("id").asLong();
    }

    void join(Client leader, Client member) {
        ok(invite(leader, member.name));
        ok(member.post("/api/v1/alliances/" + allianceOf(leader) + "/join", null));
    }

    /** Verbund aus {@code size} Spielern mit Wache, der erste führt ihn. */
    List<Client> alliance(int size) {
        List<Client> result = new ArrayList<>();
        Client leader = settled();
        found(leader);
        result.add(leader);
        for (int i = 1; i < size; i++) {
            Client member = settled();
            join(leader, member);
            result.add(member);
        }
        return result;
    }

    static void ok(Response response) {
        assertThat(response.status()).as("%s", response.body()).isBetween(200, 299);
    }

    long allianceOf(Client client) {
        return db.sql("SELECT coalesce((SELECT alliance_id FROM alliance_members WHERE user_id = :id), 0)")
                .param("id", client.id).query(Long.class).single();
    }

    String rankOf(Client client) {
        String name = db.sql("SELECT coalesce((SELECT k.name FROM alliance_members m JOIN alliance_ranks k ON k.id = m.rank_id WHERE m.user_id = :id), '-')")
                .param("id", client.id).query(String.class).single();
        return RANKS.entrySet().stream().filter(e -> e.getValue().equals(name)).map(Map.Entry::getKey).findFirst().orElse(name);
    }

    Response put(Client client, String path, Object body) {
        return client.send("PUT", path, body, true);
    }

    Response delete(Client client, String path) {
        return client.send("DELETE", path, null, true);
    }

    Response invite(Client client, String name) {
        return client.post("/api/v1/alliance/invitations", Map.of("name", name));
    }

    Response apply(Client client, long alliance) {
        return client.post("/api/v1/alliances/" + alliance + "/application", Map.of("text", "Hallo"));
    }

    Response accept(Client client, Client applicant) {
        return client.post("/api/v1/alliance/requests/" + applicant.id + "/accept", null);
    }

    Response rank(Client client, Client target, String rank) {
        return put(client, "/api/v1/alliance/members/" + target.id + "/rank", Map.of("rankId", rankId(target, rank)));
    }

    /** Nummer eines der Ränge, mit denen jeder Verbund beginnt, im Verbund dieses Mitglieds. */
    long rankId(Client member, String rank) {
        return db.sql("SELECT coalesce((SELECT k.id FROM alliance_ranks k JOIN alliance_members m ON m.alliance_id = k.alliance_id "
                        + "WHERE m.user_id = :id AND k.name = :name), 0)")
                .param("id", member.id).param("name", RANKS.getOrDefault(rank, rank)).query(Long.class).single();
    }

    /** Entfernt ein Mitglied, mit sich selbst als Ziel ist es der Austritt. */
    Response kick(Client client, Client target) {
        return delete(client, "/api/v1/alliance/members/" + target.id);
    }

    Response leave(Client client) {
        return kick(client, client);
    }

    Response dissolve(Client client) {
        return delete(client, "/api/v1/alliance");
    }

    Response donate(Client client, long amount) {
        return client.post("/api/v1/alliance/donations", Map.of("amount", amount));
    }

    Response tax(Client client, int percent) {
        return put(client, "/api/v1/alliance/tax", Map.of("percent", percent));
    }

    long treasury(long alliance) {
        return value("SELECT treasury FROM alliances WHERE id = :id", alliance, Long.class);
    }

    /** Summe aller Zeilen im Auszug, sie muss immer dem Kassenstand entsprechen. */
    long bookedSum(long alliance) {
        return value("SELECT coalesce(sum(amount), 0) FROM alliance_transactions WHERE alliance_id = :id", alliance,
                Long.class);
    }

    Response allianceBuild(Client client, String type) {
        return client.post("/api/v1/alliance/buildings",
                Map.of("type", type, "name", "Verbundsbau", "lat", BERLIN.lat(), "lon", BERLIN.lon()));
    }

    Response allianceExtend(Client client, long building, String key) {
        return client.post("/api/v1/alliance/buildings/" + building + "/extensions", Map.of("key", key));
    }

    /** Füllt die Kasse per Spende und baut ein Verbundsgebäude. */
    long allianceBuilding(Client leader, String type) {
        ok(donate(leader, 200_000));
        Response response = allianceBuild(leader, type);
        ok(response);
        return response.body().get("id").asLong();
    }

    Response share(Client client, long mission) {
        return client.post("/api/v1/missions/" + mission + "/share", null);
    }

    Response startMajor(Client client, String template) {
        return client.post("/api/v1/alliance/major-missions",
                Map.of("template", template, "lat", SCENE.lat(), "lon", SCENE.lon()));
    }

    Response abortMajor(Client client, long mission) {
        return delete(client, "/api/v1/alliance/major-missions/" + mission);
    }

    Response say(Client client, String text, Long recipient) {
        return client.post("/api/v1/chat",
                recipient == null ? Map.of("text", text) : Map.of("text", text, "recipientId", recipient));
    }

    JsonNode state(Client client) {
        Response response = client.get("/api/v1/state");
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body();
    }

    /** IDs aus einer Liste des Gesamtzustands. */
    List<Long> stateIds(Client client, String field) {
        List<Long> result = new ArrayList<>();
        state(client).get(field).forEach(n -> result.add(n.get("id").asLong()));
        return result;
    }

    List<String> chatTexts(Client client) {
        List<String> result = new ArrayList<>();
        state(client).get("chat").forEach(n -> result.add(n.get("text").asText()));
        return result;
    }

    long lastMessage(Client author) {
        return value("SELECT max(id) FROM chat_messages WHERE user_id = :id", author.id, Long.class);
    }

    /** Fahrzeuge eines Spielers, die noch einem Einsatz zugeordnet sind. */
    long assigned(long mission, Client client) {
        return db.sql("SELECT count(*) FROM vehicles WHERE current_mission_id = :m AND user_id = :u")
                .param("m", mission).param("u", client.id).query(Long.class).single();
    }
}
