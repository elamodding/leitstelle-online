package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.staff.PersonnelService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Wachen aus Versionen ohne Personal erhalten beim Start Personal und Besatzungen. */
class UpgradeTest extends StaffFixtures {

    @Autowired
    PersonnelService personnel;

    /** Stand nach der Migration V5: kein Personal, Fahrzeuge voll besetzt ohne Ausbildungen. */
    private void asOldVersion(Client client) {
        db.sql("DELETE FROM personnel WHERE user_id = :u").param("u", client.id).update();
        db.sql("UPDATE buildings SET staffed = false WHERE user_id = :u").param("u", client.id).update();
        db.sql("UPDATE vehicles v SET crew = t.max_crew, crew_trainings_json = '{}' FROM vehicle_types t "
                + "WHERE t.id = v.type_id AND v.user_id = :u").param("u", client.id).update();
    }

    private List<Map<String, Object>> snapshot(Client client) {
        List<Map<String, Object>> result = db.sql("SELECT id, building_id, vehicle_id, name, "
                        + "trainings_json::text AS t FROM personnel WHERE user_id = :u ORDER BY id")
                .param("u", client.id).query().listOfRows();
        result.addAll(db.sql("SELECT id, crew, status, crew_trainings_json::text AS t, version FROM vehicles "
                + "WHERE user_id = :u ORDER BY id").param("u", client.id).query().listOfRows());
        return result;
    }

    @Test
    void oldStationsGetFullCrewsWithRequiredTrainings() {
        Client player = rich();
        long fire = station(player);
        long ems = building(player, "rettungswache", "Rettung");
        long doctorBase = building(player, "notarztstandort", "Notarzt");
        long busy = bought(player, fire, "lf-20");
        long idle = bought(player, fire, "lf-20");
        long rtw = bought(player, ems, "rtw");
        long nef = bought(player, ems, "nef");
        travelMillis = 50;
        player.alarm(mission(player, 600, 100), busy);
        awaitStatus(busy, 4);
        asOldVersion(player);

        personnel.run(null);

        assertThat(status(busy)).isEqualTo(4);
        for (long vehicle : new long[] {busy, idle}) {
            assertThat(crewOf(vehicle)).hasSize(9);
            assertThat(crew(vehicle)).isEqualTo(9);
        }
        assertThat(status(idle)).isEqualTo(2);
        // Die Besatzungen sind größer als das Grundpersonal, also bleibt niemand übrig.
        assertThat(staffOf(fire)).hasSize(18);
        assertThat(staffOf(ems)).hasSize(4);
        assertThat(crew(rtw)).isEqualTo(2);
        assertThat(crewOf(nef)).hasSize(2);
        assertThat(trained(nef, "notarzt")).isEqualTo(1);
        assertThat(status(nef)).isEqualTo(2);
        assertThat(staffOf(doctorBase)).hasSize(2);
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id AND jsonb_exists(trainings_json, 'notarzt')",
                doctorBase, Long.class)).isEqualTo(1);
        assertThat(value("SELECT count(*) FROM buildings WHERE user_id = :id AND NOT staffed", player.id,
                Long.class)).isZero();

        var after = snapshot(player);
        personnel.run(null);
        assertThat(snapshot(player)).isEqualTo(after);
    }

    @Test
    void remainingBaseStaffIsAddedBesideSmallCrews() {
        Client player = player();
        long station = station(player);
        long vehicle = bought(player, station, "tsf-w");
        asOldVersion(player);

        personnel.run(null);

        assertThat(crewOf(vehicle)).hasSize(6);
        assertThat(staffOf(station)).hasSize(12);
        assertThat(freeOf(station)).hasSize(6);
    }
}
