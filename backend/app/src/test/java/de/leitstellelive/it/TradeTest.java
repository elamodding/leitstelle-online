package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.admin.PlayerService;
import de.leitstellelive.economy.BankService;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleTrade;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Fahrzeugmarkt im Verbund, Bank und vorgeplante Wachen. */
class TradeTest extends AllianceFixtures {

    @Autowired
    VehicleTrade trade;
    @Autowired
    BankService bank;
    @Autowired
    VehicleRepository vehicles;
    @Autowired
    PlayerService players;

    private Client seller;
    private Client buyer;
    private long home;
    private long away;
    private long vehicle;

    @BeforeEach
    void two() {
        List<Client> members = alliance(2);
        seller = members.get(0);
        buyer = members.get(1);
        for (Client member : members) {
            db.sql("UPDATE users SET credits = 5000000 WHERE id = :id").param("id", member.id).update();
            db.sql("UPDATE alliance_members SET joined_at = now() - interval '30 days' WHERE user_id = :id").param("id", member.id).update();
        }
        home = building(seller, "feuerwache", "Alte Wache");
        away = building(buyer, "feuerwache", "Neue Wache");
        vehicle = seller.buy(home, "lf-20").body().get("id").asLong();
        // Das erste Grundfahrzeug muss bezahlbar bleiben, deshalb steht noch eines da.
        seller.buy(home, "lf-20");
    }

    private Response offer(String kind, long price, int days) {
        Map<String, Object> body = new HashMap<>(Map.of("vehicleId", vehicle, "kind", kind, "price", price, "days", days));
        return seller.post("/api/v1/market/offers", body);
    }

    private long offerId() {
        return db.sql("SELECT id FROM vehicle_offers WHERE vehicle_id = :id").param("id", vehicle).query(Long.class).single();
    }

    private Response accept(Client client, long price) {
        return client.post("/api/v1/market/offers/" + offerId() + "/accept", Map.of("buildingId", away, "price", price));
    }

    private long owner() {
        return db.sql("SELECT user_id FROM vehicles WHERE id = :id").param("id", vehicle).query(Long.class).single();
    }

    private long price() {
        JsonNode range = seller.get("/api/v1/market/range/" + vehicle).body();
        assertThat(range.get("min").asLong()).isPositive().isLessThan(range.get("max").asLong());
        assertThat(offer("SALE", range.get("max").asLong() + 1, 0).status()).isEqualTo(400);
        assertThat(offer("SALE", range.get("min").asLong() - 1, 0).status()).isEqualTo(400);
        return range.get("min").asLong();
    }

    @Test
    void sellingMovesVehicleAndMoney() {
        long price = price();
        ok(offer("SALE", price, 0));
        assertThat(accept(seller, price).status()).isEqualTo(409);
        assertThat(accept(buyer, price - 1).status()).isEqualTo(409);
        long sellerBefore = credits(seller);
        long buyerBefore = credits(buyer);
        ok(accept(buyer, price));
        assertThat(owner()).isEqualTo(buyer.id);
        assertThat(credits(seller)).isEqualTo(sellerBefore + price);
        assertThat(credits(buyer)).isEqualTo(buyerBefore - price);
        assertThat(db.sql("SELECT building_id FROM vehicles WHERE id = :id").param("id", vehicle).query(Long.class).single()).isEqualTo(away);
        assertThat(db.sql("SELECT count(*) FROM personnel p JOIN buildings b ON b.id = p.building_id WHERE p.vehicle_id = :id AND b.user_id <> :user").param("id", vehicle)
                .param("user", buyer.id).query(Long.class).single()).isZero();
        // Weiterverkauf bringt höchstens den selbst bezahlten Preis.
        assertThat(buyer.get("/api/v1/market/range/" + vehicle).body().get("max").asLong()).isEqualTo(price);
    }

    @Test
    void buyingBackDoesNotCountTheOldPriceAgain() {
        long price = price();
        ok(offer("SALE", price, 0));
        ok(accept(buyer, price));
        assertThat(db.sql("SELECT bought_in IS NULL FROM vehicles WHERE id = :id").param("id", vehicle).query(Boolean.class).single()).as("kein Kauf ab Werk").isTrue();
        ok(buyer.post("/api/v1/market/offers", Map.of("vehicleId", vehicle, "kind", "SALE", "price", price, "days", 0)));
        ok(seller.post("/api/v1/market/offers/" + offerId() + "/accept", Map.of("buildingId", home, "price", price)));
        assertThat(seller.get("/api/v1/market/range/" + vehicle).body().get("max").asLong()).isEqualTo(price);
    }

    @Test
    void newMembersCreditsAndTheWeekLimitStopTrades() {
        long price = price();
        ok(offer("SALE", price, 0));
        db.sql("UPDATE alliance_members SET joined_at = now() WHERE user_id = :id").param("id", buyer.id).update();
        assertThat(accept(buyer, price).status()).isEqualTo(409);
        db.sql("UPDATE alliance_members SET joined_at = now() - interval '30 days' WHERE user_id = :id").param("id", buyer.id).update();
        settings.set("trade.perWeek", 0);
        assertThat(accept(buyer, price).status()).isEqualTo(409);
        settings.set("trade.perWeek", 5);
        db.sql("INSERT INTO bank_credits (user_id, amount, interest, days, rate, remaining, taken_at, next_at) VALUES (:id, 1000, 0, 7, 143, 1000, now(), now() + interval '1 day')")
                .param("id", buyer.id).update();
        assertThat(accept(buyer, price).status()).isEqualTo(409);
        assertThat(owner()).isEqualTo(seller.id);
    }

    @Test
    void lentVehiclesComeBack() {
        ok(offer("LOAN", 0, 2));
        long before = credits(buyer);
        ok(accept(buyer, 0));
        assertThat(owner()).isEqualTo(buyer.id);
        assertThat(credits(buyer)).isEqualTo(before);
        // Geliehenes lässt sich weder verkaufen noch weitergeben, beide Wachen bleiben stehen.
        assertThat(buyer.send("DELETE", "/api/v1/vehicles/" + vehicle + "?price=0", null, true).status()).isGreaterThanOrEqualTo(400);
        assertThat(buyer.post("/api/v1/market/offers", Map.of("vehicleId", vehicle, "kind", "LOAN", "price", 0, "days", 1)).status()).isEqualTo(409);
        db.sql("UPDATE vehicle_loans SET ends_at = now() - interval '1 minute' WHERE vehicle_id = :id").param("id", vehicle).update();
        trade.returnDue();
        assertThat(owner()).isEqualTo(seller.id);
        assertThat(db.sql("SELECT building_id FROM vehicles WHERE id = :id").param("id", vehicle).query(Long.class).single()).isEqualTo(home);
        assertThat(db.sql("SELECT count(*) FROM vehicle_loans WHERE vehicle_id = :id").param("id", vehicle).query(Long.class).single()).isZero();
    }

    @Test
    void lentVehiclesOnTheRoadWaitUntilTheyAreHome() {
        ok(offer("LOAN", 0, 2));
        ok(accept(buyer, 0));
        db.sql("UPDATE vehicles SET status = 4 WHERE id = :id").param("id", vehicle).update();
        ok(seller.send("DELETE", "/api/v1/market/loans/" + vehicle, null, true));
        assertThat(owner()).isEqualTo(buyer.id);
        db.sql("UPDATE vehicles SET status = 1 WHERE id = :id").param("id", vehicle).update();
        assertThat(vehicles.find(vehicle).orElseThrow().isAvailable()).as("auf dem Rückweg kein neuer Alarm").isFalse();
        db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", vehicle).update();
        trade.returnDue();
        assertThat(owner()).isEqualTo(seller.id);
    }

    @Test
    void leavingTheAllianceEndsTheLoan() {
        ok(offer("LOAN", 0, 2));
        ok(accept(buyer, 0));
        db.sql("DELETE FROM alliance_members WHERE user_id = :id").param("id", buyer.id).update();
        trade.returnDue();
        assertThat(owner()).isEqualTo(seller.id);
    }

    @Test
    void deletingTheBorrowerReturnsTheVehicle() {
        ok(offer("LOAN", 0, 2));
        ok(accept(buyer, 0));
        trade.settle(buyer.id);
        assertThat(owner()).isEqualTo(seller.id);
    }

    @Test
    void deletingWaitsForTheVehicleButRemembersTheRecall() {
        ok(offer("LOAN", 0, 2));
        ok(accept(buyer, 0));
        db.sql("UPDATE vehicles SET status = 4 WHERE id = :id").param("id", vehicle).update();
        assertThatThrownBy(() -> players.delete(seller.id)).hasMessageContaining("unterwegs");
        assertThat(db.sql("SELECT recalled FROM vehicle_loans WHERE vehicle_id = :id").param("id", vehicle).query(Boolean.class).single()).isTrue();
        db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", vehicle).update();
        // Die Leitung muss ihren Verbund sonst erst übergeben.
        db.sql("DELETE FROM alliances").update();
        players.delete(seller.id);
        assertThat(db.sql("SELECT count(*) FROM vehicles WHERE id = :id").param("id", vehicle).query(Long.class).single()).isZero();
        assertThat(db.sql("SELECT count(*) FROM users WHERE id = :id").param("id", buyer.id).query(Long.class).single()).isOne();
    }

    @Test
    void practiceMoneyPaysNoCredit() {
        db.sql("INSERT INTO bank_credits (user_id, amount, interest, days, rate, remaining, taken_at, next_at) VALUES (:id, 1000, 0, 7, 143, 1000, now(), now() + interval '1 day')")
                .param("id", buyer.id).update();
        db.sql("UPDATE users SET practice_json = '{}' WHERE id = :id").param("id", buyer.id).update();
        assertThat(buyer.post("/api/v1/bank/payoff", Map.of("amount", 1000)).status()).isEqualTo(409);
        db.sql("UPDATE users SET practice_json = NULL WHERE id = :id").param("id", buyer.id).update();
        ok(buyer.post("/api/v1/bank/payoff", Map.of("amount", 1000)));
    }

    @Test
    void bankLendsCollectsAndCharges() {
        assertThat(buyer.post("/api/v1/bank/credit", Map.of("amount", 10000, "days", 7)).status()).isEqualTo(409);
        db.sql("UPDATE users SET created_at = now() - interval '30 days' WHERE id = :id").param("id", buyer.id).update();
        long max = buyer.get("/api/v1/bank").body().get("max").asLong();
        assertThat(max).isGreaterThanOrEqualTo(100_000);
        assertThat(buyer.post("/api/v1/bank/credit", Map.of("amount", max + 1, "days", 7)).status()).isEqualTo(400);
        long before = credits(buyer);
        ok(buyer.post("/api/v1/bank/credit", Map.of("amount", 70000, "days", 7)));
        assertThat(credits(buyer)).isEqualTo(before + 70000);
        assertThat(buyer.post("/api/v1/bank/credit", Map.of("amount", 1000, "days", 7)).status()).isEqualTo(409);
        assertThat(buyer.post("/api/v1/alliance/donations", Map.of("amount", 1000)).status()).isGreaterThanOrEqualTo(400);

        // Erste Rate gedeckt: 72.800 in sieben Raten.
        due();
        assertThat(credits(buyer)).isEqualTo(before + 70000 - 10400);
        // Zweite nicht: Der Rest bleibt offen und kostet 2 %.
        db.sql("UPDATE users SET credits = 400 WHERE id = :id").param("id", buyer.id).update();
        due();
        JsonNode credit = buyer.get("/api/v1/bank").body().get("credit");
        assertThat(credits(buyer)).isZero();
        assertThat(credit.get("fees").asLong()).isEqualTo(200);
        assertThat(credit.get("arrears").asLong()).isEqualTo(10200);
        assertThat(credit.get("remaining").asLong()).isEqualTo(72800 - 10400 - 400 + 200);

        db.sql("UPDATE users SET credits = 100000 WHERE id = :id").param("id", buyer.id).update();
        long payoff = credit.get("payoff").asLong();
        assertThat(payoff).isLessThan(credit.get("remaining").asLong());
        assertThat(buyer.post("/api/v1/bank/payoff", Map.of("amount", payoff - 1)).status()).isEqualTo(409);
        ok(buyer.post("/api/v1/bank/payoff", Map.of("amount", payoff)));
        assertThat(credits(buyer)).isEqualTo(100000 - payoff);
        assertThat(buyer.get("/api/v1/bank").body().hasNonNull("credit")).isFalse();
    }

    private void due() {
        db.sql("UPDATE bank_credits SET next_at = next_at - interval '1 day', taken_at = taken_at - interval '1 day' WHERE user_id = :id AND paid_at IS NULL")
                .param("id", buyer.id).update();
        bank.collect();
    }

    @Test
    void plannedSitesBelongToTheirPlayer() {
        Map<String, Object> site = Map.of("type", "feuerwache", "name", "Wache Nord", "lat", BERLIN.lat(), "lon", BERLIN.lon());
        JsonNode list = seller.post("/api/v1/planned-sites", site).body();
        long id = list.get(0).get("id").asLong();
        assertThat(buyer.get("/api/v1/planned-sites").body()).isEmpty();
        assertThat(delete(buyer, "/api/v1/planned-sites/" + id).status()).isEqualTo(404);
        assertThat(put(seller, "/api/v1/planned-sites/" + id, Map.of("name", "Wache Süd", "lat", 52.4, "lon", 13.3)).body().get(0).get("name").asText()).isEqualTo("Wache Süd");
        settings.set("sites.max", 1);
        assertThat(seller.post("/api/v1/planned-sites", site).status()).isEqualTo(409);
        settings.set("sites.max", 100);
        assertThat(delete(seller, "/api/v1/planned-sites/" + id).body()).isEmpty();
    }
}
