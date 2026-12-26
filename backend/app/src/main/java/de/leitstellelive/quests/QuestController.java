package de.leitstellelive.quests;

import de.leitstellelive.users.SessionUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/quests")
class QuestController {

    private final QuestService quests;

    QuestController(QuestService quests) {
        this.quests = quests;
    }

    @GetMapping
    QuestService.Overview overview(@AuthenticationPrincipal SessionUser user) {
        return quests.of(user.id());
    }

    @PostMapping("/claim")
    QuestService.Claim claimAll(@AuthenticationPrincipal SessionUser user) {
        return quests.claim(user.id(), null);
    }

    /** Eine Rakete, ein Weihnachtsmann oder was am Feiertag sonst auftaucht. */
    @PostMapping("/catch")
    QuestService.Overview catchFigure(@AuthenticationPrincipal SessionUser user) {
        return quests.catchFigure(user.id());
    }

    @PostMapping("/{id}/claim")
    QuestService.Claim claim(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return quests.claim(user.id(), id);
    }
}
