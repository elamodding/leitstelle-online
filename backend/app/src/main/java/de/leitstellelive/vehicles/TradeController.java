package de.leitstellelive.vehicles;

import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Fahrzeugmarkt im Verbund. */
@RestController
@RequestMapping("/api/v1/market")
class TradeController {

    /** @param buyerId nur dieses Mitglied, ohne Angabe der ganze Verbund */
    record OfferRequest(long vehicleId, @NotNull(message = "Verkaufen oder verleihen?") VehicleTrade.Kind kind, Long buyerId, long price, int days) {
    }

    /** @param price Preis, den der Spieler gesehen hat */
    record AcceptRequest(long buildingId, long price) {
    }

    private final VehicleTrade trade;
    private final RateLimiter limiter;

    TradeController(VehicleTrade trade, RateLimiter limiter) {
        this.trade = trade;
        this.limiter = limiter;
    }

    @GetMapping
    VehicleTrade.Market market(@AuthenticationPrincipal SessionUser user) {
        return trade.of(user.id());
    }

    @GetMapping("/range/{vehicleId}")
    VehicleTrade.Range range(@AuthenticationPrincipal SessionUser user, @PathVariable long vehicleId) {
        return trade.range(user.id(), vehicleId);
    }

    @PostMapping("/offers")
    VehicleTrade.Market offer(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody OfferRequest body) {
        limiter.check("offer:" + user.id(), 30, Duration.ofMinutes(10));
        trade.offer(user.id(), body.vehicleId, body.kind, body.buyerId, body.price, body.days);
        return trade.of(user.id());
    }

    @DeleteMapping("/offers/{id}")
    VehicleTrade.Market withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        trade.withdraw(user.id(), id);
        return trade.of(user.id());
    }

    @PostMapping("/offers/{id}/accept")
    VehicleTrade.Market accept(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody AcceptRequest body) {
        trade.accept(user.id(), id, body.buildingId, body.price);
        return trade.of(user.id());
    }

    @DeleteMapping("/loans/{vehicleId}")
    VehicleTrade.Market end(@AuthenticationPrincipal SessionUser user, @PathVariable long vehicleId) {
        trade.end(user.id(), vehicleId);
        return trade.of(user.id());
    }
}
