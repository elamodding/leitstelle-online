package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Fest gekoppelte Fahrzeuge. */
class PairTest extends AllianceFixtures {

    private Response pair(Client player, long vehicle, Long partner) {
        Map<String, Object> body = new HashMap<>();
        body.put("partnerId", partner);
        return player.send("PUT", "/api/v1/vehicles/" + vehicle + "/partner", body, true);
    }

    private Long partner(long vehicle) {
        return db.sql("SELECT partner_id FROM vehicles WHERE id = :id").param("id", vehicle).query((rs, i) -> {
            long id = rs.getLong(1);
            return rs.wasNull() ? null : id;
        }).optional().orElse(null);
    }

    @Test
    void pairsPointAtEachOther() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        long a = player.buy(station, "lf-20").body().get("id").asLong();
        long b = player.buy(station, "dlk-23").body().get("id").asLong();
        long c = player.buy(station, "elw-1").body().get("id").asLong();
        assertThat(pair(player, a, a).status()).isEqualTo(400);
        assertThat(pair(player, a, b).body().get("partnerId").asLong()).isEqualTo(b);
        assertThat(partner(b)).isEqualTo(a);
        assertThat(pair(player, c, a).status()).isEqualTo(200);
        assertThat(partner(a)).isEqualTo(c);
        assertThat(partner(b)).isNull();
        assertThat(pair(rich(), a, b).status()).isEqualTo(404);
        assertThat(pair(player, a, null).status()).isEqualTo(200);
        assertThat(partner(c)).isNull();
    }
}
