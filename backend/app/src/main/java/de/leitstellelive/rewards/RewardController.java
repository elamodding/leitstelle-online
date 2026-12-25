package de.leitstellelive.rewards;

import de.leitstellelive.users.SessionUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class RewardController {

    private final RewardService rewards;
    private final BoosterService boosters;

    RewardController(RewardService rewards, BoosterService boosters) {
        this.rewards = rewards;
        this.boosters = boosters;
    }

    @PostMapping("/rewards/daily/claim")
    RewardService.Claim daily(@AuthenticationPrincipal SessionUser user) {
        return rewards.claimDaily(user.id());
    }

    @PostMapping("/rewards/specials/{id}/claim")
    RewardService.Claim special(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return rewards.claimSpecial(user.id(), id);
    }

    @PostMapping("/boosters/{id}/use")
    RewardService.Rewards use(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        boosters.use(user.id(), id);
        return rewards.of(user.id());
    }
}
