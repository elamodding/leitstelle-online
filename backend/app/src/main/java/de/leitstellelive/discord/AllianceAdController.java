package de.leitstellelive.discord;

import de.leitstellelive.alliances.AllianceAds;
import de.leitstellelive.chat.ChatService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Werbung des eigenen Verbunds auf Discord. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/alliance/ads")
class AllianceAdController {

    /** @param available der Bot läuft, der Kanal steht und Werbung ist erlaubt */
    record Offer(boolean available, long pricePerDay, long perDay, long maxDays, List<AllianceAds.Ad> ads) {
    }

    record BookRequest(@NotBlank(message = "Der Text fehlt.")
                       @Size(min = 20, max = AllianceAds.MAX_TEXT, message = "Der Text hat 20 bis 1000 Zeichen.")
                       @Pattern(regexp = "[\\P{Cntrl}\\n\\r\\t]*", message = "Steuerzeichen sind nicht erlaubt.") String text,
                       int days, long price) {
    }

    private final AllianceAds ads;
    private final DiscordBot bot;
    private final ChatService chat;
    private final GameSettings settings;
    private final RateLimiter limiter;

    AllianceAdController(AllianceAds ads, DiscordBot bot, ChatService chat, GameSettings settings, RateLimiter limiter) {
        this.ads = ads;
        this.bot = bot;
        this.chat = chat;
        this.settings = settings;
        this.limiter = limiter;
    }

    @GetMapping
    Offer offer(@AuthenticationPrincipal SessionUser user) {
        return new Offer(bot.takesAds(), settings.getLong("alliance.adPricePerDay"), settings.getLong("alliance.adPerDay"),
                settings.getLong("alliance.adMaxDays"), ads.ofMember(user.id()));
    }

    @PostMapping
    Offer book(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody BookRequest body) {
        limiter.check("alliance-ad:" + user.id(), 10, Duration.ofMinutes(10));
        chat.requireNotMuted(user.id());
        if (!bot.takesAds()) {
            throw ApiException.conflict("Werbung ist gerade nicht möglich. Versuche es später noch einmal.");
        }
        ads.book(user.id(), body.text, body.days, body.price);
        bot.adsChanged();
        return offer(user);
    }

    @DeleteMapping("/{id}")
    Offer stop(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        ads.stop(user.id(), id);
        return offer(user);
    }
}
