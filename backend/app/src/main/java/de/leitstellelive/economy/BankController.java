package de.leitstellelive.economy;

import de.leitstellelive.users.SessionUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/bank")
class BankController {

    record CreditRequest(long amount, int days) {
    }

    /** @param amount Betrag, den der Spieler gesehen und bestätigt hat */
    record PayOffRequest(long amount) {
    }

    private final BankService bank;

    BankController(BankService bank) {
        this.bank = bank;
    }

    @GetMapping
    BankService.Overview overview(@AuthenticationPrincipal SessionUser user) {
        return bank.of(user.id());
    }

    @PostMapping("/credit")
    BankService.Overview take(@AuthenticationPrincipal SessionUser user, @RequestBody CreditRequest body) {
        bank.take(user.id(), body.amount, body.days);
        return bank.of(user.id());
    }

    @PostMapping("/payoff")
    BankService.Overview payOff(@AuthenticationPrincipal SessionUser user, @RequestBody PayOffRequest body) {
        bank.payOff(user.id(), body.amount);
        return bank.of(user.id());
    }
}
