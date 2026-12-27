package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.content.Catalog.PersonGroup;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Die Verbandsleitung beantwortet Sprechwünsche der Mitglieder. */
class RadioDutyTest extends AllianceFixtures {

    @Test
    void leadersAnswerForMembers() {
        List<Client> members = alliance(3);
        Client leader = members.get(0);
        Client owner = members.get(1);
        Client other = members.get(2);
        long hospital = building(owner, "krankenhaus", "Klinik");
        long station = building(owner, "rettungswache", "Rettungswache");
        long rtw = owner.buy(station, "rtw").body().get("id").asLong();
        long mission = mission(owner, "[]", 600, 0, patient(null, 0, 1, 1), PersonGroup.NONE);
        owner.alarm(mission, rtw);
        awaitStatus(rtw, 5);

        assertThat(options(other, rtw).status()).isEqualTo(404);
        assertThat(leader.get("/api/v1/state").body().get("allianceRadio").toString()).contains("\"vehicleId\":" + rtw);
        db.sql("UPDATE users SET settings_json = jsonb_set(coalesce(settings_json, '{}'), '{leaderRadio}', 'false') WHERE id = :id").param("id", owner.id).update();
        assertThat(depart(leader, rtw, hospital).status()).isEqualTo(403);
        db.sql("UPDATE users SET settings_json = settings_json - 'leaderRadio' WHERE id = :id").param("id", owner.id).update();
        assertThat(options(leader, rtw).status()).isEqualTo(200);
        assertThat(depart(leader, rtw, hospital).status()).isEqualTo(204);
        assertThat(status(rtw)).isNotEqualTo(5);
        assertThat(db.sql("SELECT text FROM radio_messages WHERE user_id = :id AND control ORDER BY id DESC LIMIT 1").param("id", owner.id).query(String.class).single())
                .contains(leader.name);
        assertThat(depart(leader, rtw, hospital).status()).isEqualTo(409);
    }
}
