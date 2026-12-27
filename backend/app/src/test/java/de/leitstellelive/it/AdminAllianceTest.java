package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Verbünde durch das Team verwalten. */
class AdminAllianceTest extends AdminFixtures {

    private JsonNode alliance(Client admin, long id) {
        Response response = admin.get(ADMIN + "/alliances/" + id);
        ok(response);
        return response.body();
    }

    @Test
    void createEditAndDissolve() {
        Client admin = admin(Role.ADMIN);
        Client leader = player();
        String name = allianceName();
        Response created = admin.post(ADMIN + "/alliances",
                Map.of("name", name, "tag", tag(), "description", "", "leaderId", leader.id));
        ok(created);
        long id = created.body().get("id").asLong();
        assertThat(rankOf(leader)).isEqualTo("LEADER");
        ok(put(admin, ADMIN + "/alliances/" + id, Map.of("name", name + "x", "tag", "X" + tag().substring(1),
                "description", "Neu", "rules", "Nett sein", "notice", "Aushang")));
        ok(put(admin, ADMIN + "/alliances/" + id + "/tax", Map.of("percent", 10)));
        JsonNode detail = alliance(admin, id);
        assertThat(detail.get("name").asText()).isEqualTo(name + "x");
        assertThat(detail.get("rules").asText()).isEqualTo("Nett sein");
        assertThat(detail.get("taxPercent").asInt()).isEqualTo(10);
        assertThat(admin.get(ADMIN + "/alliances?q=" + id).body()).anyMatch(a -> a.get("id").asLong() == id);
        for (String sort : List.of("MEMBERS", "NAME", "TAG", "ACTIVE", "TREASURY", "TAX", "MISSIONS", "CREATED")) {
            assertThat(admin.get(ADMIN + "/alliances?filter=ALONE&ascending=true&sort=" + sort + "&q=" + name.substring(8)).body()).hasSize(1);
        }
        assertThat(admin.get(ADMIN + "/alliances?filter=BUSY&q=" + name.substring(8)).body()).isEmpty();
        assertThat(admin.get(ADMIN + "/alliances/counts?q=" + name.substring(8)).body().get("ALONE").asLong()).isEqualTo(1);
        ok(delete(admin, ADMIN + "/alliances/" + id));
        assertThat(allianceOf(leader)).isZero();
        assertThat(audit(admin, "alliance", id)).hasSize(4);
    }

    @Test
    void treasuryBookingsAreVisibleToMembers() {
        Client admin = admin(Role.ADMIN);
        Client leader = settled();
        long id = found(leader);
        String path = ADMIN + "/alliances/" + id + "/treasury";
        ok(admin.post(path, Map.of("amount", 5000, "set", false, "reason", "Preis")));
        ok(admin.post(path, Map.of("amount", 1200, "set", true, "reason", "Korrektur")));
        assertThat(treasury(id)).isEqualTo(1200);
        assertThat(bookedSum(id)).isEqualTo(1200);
        assertThat(admin.post(path, Map.of("amount", -1201, "set", false, "reason", "x")).status()).isEqualTo(409);
        assertThat(alliance(admin, id).at("/transactions/0/reason").asText()).isEqualTo("Admin-Buchung: Korrektur");
    }

    @Test
    void membersMoveBetweenAlliancesAndLeadershipIsTransferred() {
        Client admin = admin(Role.ADMIN);
        List<Client> first = alliance(2);
        Client other = settled();
        long target = found(other);
        Client mover = first.get(1);
        ok(admin.post(ADMIN + "/alliances/" + target + "/members", Map.of("userId", mover.id)));
        assertThat(allianceOf(mover)).isEqualTo(target);
        assertThat(admin.post(ADMIN + "/alliances/" + target + "/members", Map.of("userId", first.get(0).id)).status())
                .as("Leitung").isEqualTo(409);

        ok(put(admin, ADMIN + "/players/" + mover.id + "/rank", Map.of("rankId", rankId(mover, "LEADER"))));
        assertThat(rankOf(mover)).isEqualTo("LEADER");
        assertThat(audit(admin, "alliance", target).toString()).contains(mover.name);
        assertThat(rankOf(other)).isEqualTo("CO_LEADER");
        assertThat(put(admin, ADMIN + "/players/" + mover.id + "/rank", Map.of("rankId", rankId(mover, "MEMBER"))).status())
                .isEqualTo(409);
        ok(delete(admin, ADMIN + "/players/" + other.id + "/alliance"));
        assertThat(allianceOf(other)).isZero();
        assertThat(audit(admin, "alliance", target).toString()).contains(other.name);
        ok(delete(admin, ADMIN + "/players/" + other.id));
        assertThat(audit(admin, "alliance", target).toString()).doesNotContain(other.name).contains(mover.name);
    }

    @Test
    void mergeMovesMembersTreasuryAndBuildings() {
        Client admin = admin(Role.ADMIN);
        List<Client> source = alliance(2);
        Client leader = settled();
        long target = found(leader);
        long from = allianceOf(source.get(0));
        ok(admin.post(ADMIN + "/alliances/" + from + "/treasury", Map.of("amount", 700, "set", false, "reason", "x")));
        Response built = admin.post(ADMIN + "/buildings", Map.of("allianceId", from, "type", "krankenhaus", "name",
                "Klinik", "lat", BERLIN.lat(), "lon", BERLIN.lon()));
        ok(built);
        long shared = mission(source.get(0), 300, 100);
        ok(share(source.get(0), shared));

        // Von vier bezahlten Nachrichten ist eine gesendet, der Rest kommt zurück.
        db.sql("INSERT INTO alliance_ads (alliance_id, text, days, price, total, sent, next_at) "
                + "VALUES (:id, 'Kommt zu uns', 1, 400, 4, 1, now() + interval '1 day')").param("id", from).update();

        ok(admin.post(ADMIN + "/alliances/" + target + "/merge", Map.of("sourceId", from)));
        JsonNode merged = alliance(admin, target);
        assertThat(merged.get("members")).hasSize(3);
        assertThat(merged.get("treasury").asLong()).isEqualTo(1000);
        assertThat(merged.at("/buildings/0/id").asLong()).isEqualTo(built.body().get("id").asLong());
        assertThat(rankOf(source.get(0))).isEqualTo("MEMBER");
        assertThat(admin.get(ADMIN + "/alliances/" + from).status()).isEqualTo(404);
        assertThat(missionState(shared)).isEqualTo("OPEN");
        assertThat(admin.post(ADMIN + "/alliances/" + target + "/merge", Map.of("sourceId", target)).status())
                .isEqualTo(400);
    }
}
