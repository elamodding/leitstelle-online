package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.RewardsChanged;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.rewards.BoosterService.Booster;
import de.leitstellelive.rewards.BoosterService.Gift;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService.Scope;
import de.leitstellelive.rewards.RewardService;
import de.leitstellelive.rewards.RewardService.Special;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Booster vergeben und zurücknehmen, besondere Belohnungen planen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/boosters")
@Requires(Permission.BOOSTERS)
public class BoosterAdminController {

    /** @param claims so viele Spieler haben sie abgeholt */
    record SpecialRow(Special reward, long claims) {
    }

    /** @param stock nicht eingesetzte Booster aller Spieler */
    record Overview(boolean enabled, List<Booster> active, long stock, List<SpecialRow> specials) {
    }

    record GiftRequest(@NotNull(message = "Die Art fehlt.") Kind kind,
                       @NotNull(message = "Wähle Einzelspieler oder Verbund.") Scope scope,
                       @DecimalMin(value = "1.1", message = "Die Stärke liegt zwischen 1,1 und 10.")
                       @DecimalMax(value = "10", message = "Die Stärke liegt zwischen 1,1 und 10.") double factor,
                       @Min(value = 1, message = "Die Dauer liegt zwischen 1 Minute und 7 Tagen.")
                       @Max(value = 10_080, message = "Die Dauer liegt zwischen 1 Minute und 7 Tagen.") int minutes) {
        Gift gift() {
            return new Gift(kind, scope, factor, minutes);
        }
    }

    /** @param userId nur dieser Spieler, {@code allianceId} nur dessen Mitglieder, ohne beide alle Spieler */
    record GrantRequest(Long userId, Long allianceId,
                        @NotNull(message = "Der Booster fehlt.") @Valid GiftRequest booster,
                        @Min(value = 1, message = "Vergib zwischen 1 und 20 Stück.")
                        @Max(value = 20, message = "Vergib zwischen 1 und 20 Stück.") int count,
                        @NotBlank(message = "Der Anlass fehlt.")
                        @Size(max = 100, message = "Der Anlass darf höchstens 100 Zeichen haben.") String reason) {
    }

    record Granted(int players) {
    }

    record SpecialRequest(@NotBlank(message = "Der Name fehlt.")
                          @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.") String title,
                          @NotNull(message = "Der Text fehlt.")
                          @Size(max = 500, message = "Der Text ist zu lang.") String text,
                          @NotNull(message = "Der Beginn fehlt.") Instant startAt,
                          @NotNull(message = "Das Ende fehlt.") Instant endAt,
                          @Min(value = 0, message = "Die Credits dürfen nicht negativ sein.")
                          @Max(value = 100_000_000, message = "Das sind zu viele Credits.") long credits,
                          @NotNull(message = "Die Booster fehlen.") @Size(max = 10, message = "Höchstens 10 Booster sind möglich.")
                          List<@NotNull(message = "Ungültiger Booster.") @Valid GiftRequest> boosters) {
    }

    private static final Duration MAX_LENGTH = Duration.ofDays(366);

    private final BoosterService boosters;
    private final RewardService rewards;
    private final JdbcClient db;
    private final AuditService audit;
    private final ApplicationEventPublisher events;

    BoosterAdminController(BoosterService boosters, RewardService rewards, JdbcClient db, AuditService audit,
                           ApplicationEventPublisher events) {
        this.boosters = boosters;
        this.rewards = rewards;
        this.db = db;
        this.audit = audit;
        this.events = events;
    }

    @GetMapping
    Overview overview() {
        Map<Long, Long> claims = db.sql("SELECT reward_id, count(*) FROM special_reward_claims GROUP BY reward_id")
                .query((rs, i) -> Map.entry(rs.getLong(1), rs.getLong(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return new Overview(boosters.enabled(), boosters.allActive(),
                db.sql("SELECT count(*) FROM boosters WHERE starts_at IS NULL").query(Long.class).single(),
                rewards.all().stream().map(s -> new SpecialRow(s, claims.getOrDefault(s.id(), 0L))).toList());
    }

    /** Bestand und laufende Booster eines Spielers. */
    @GetMapping("/players/{id}")
    List<Booster> ofPlayer(@PathVariable long id) {
        return java.util.stream.Stream.concat(boosters.active(id).stream(), boosters.stock(id).stream()).toList();
    }

    @PostMapping
    @Requires(Permission.BOOSTERS_GIVE)
    @Transactional
    public Granted grant(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody GrantRequest body) {
        if (body.userId != null && body.allianceId != null) {
            throw ApiException.badRequest("Wähle einen Spieler oder einen Verbund, nicht beides.");
        }
        Target target = body.userId != null
                ? new Target("player", body.userId, name("SELECT name FROM users WHERE id = :id", body.userId, "Spieler nicht gefunden."))
                : body.allianceId != null ? new Target("alliance", body.allianceId,
                        name("SELECT name FROM alliances WHERE id = :id", body.allianceId, "Verbund nicht gefunden."))
                : new Target("players", null, "Alle Spieler");
        Gift gift = body.booster.gift();
        int players = boosters.distribute(body.allianceId, body.userId, gift, body.count, body.reason.trim());
        if (body.userId != null) {
            events.publishEvent(new RewardsChanged(body.userId));
        } else if (body.allianceId != null) {
            db.sql("SELECT user_id FROM alliance_members WHERE alliance_id = :id").param("id", body.allianceId)
                    .query(Long.class).list().forEach(id -> events.publishEvent(new RewardsChanged(id)));
        } else {
            events.publishEvent(new WorldChanged());
        }
        audit.log(admin, "Booster vergeben", target, body.reason.trim(), null,
                Map.of("booster", gift.label(), "count", body.count, "players", players));
        return new Granted(players);
    }

    private String name(String sql, long id, String missing) {
        return db.sql(sql).param("id", id).query(String.class).optional().orElseThrow(() -> ApiException.notFound(missing));
    }

    /** Nimmt ihn aus dem Bestand oder beendet ihn sofort. */
    @DeleteMapping("/{id}")
    @Requires(Permission.BOOSTERS_GIVE)
    @Transactional
    public void withdraw(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Booster booster = boosters.withdraw(id);
        audit.log(admin, booster.startsAt() == null ? "Booster zurückgenommen" : "Booster beendet",
                new Target("player", booster.userId(), booster.owner()), null, Map.of("booster", booster.gift().label()), null);
    }

    /** Mit Nummer 0 entsteht eine neue besondere Belohnung. */
    @PutMapping("/specials/{id}")
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Special save(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody SpecialRequest body) {
        if (!body.endAt.isAfter(body.startAt) || body.endAt.isAfter(body.startAt.plus(MAX_LENGTH))) {
            throw ApiException.badRequest("Das Ende muss nach dem Beginn liegen, höchstens ein Jahr später.");
        }
        if (body.credits == 0 && body.boosters.isEmpty()) {
            throw ApiException.badRequest("Die Belohnung ist leer. Gib Credits oder einen Booster an.");
        }
        Special before = id == 0 ? null : special(id);
        long saved = rewards.save(new Special(id, body.title.trim(), body.text.trim(), body.startAt, body.endAt, body.credits,
                body.boosters.stream().map(GiftRequest::gift).toList()));
        Special after = special(saved);
        audit.log(admin, before == null ? "Besondere Belohnung angelegt" : "Besondere Belohnung geändert",
                new Target("reward", saved, after.title()), null, before, after);
        return after;
    }

    @DeleteMapping("/specials/{id}")
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Special special = special(id);
        rewards.delete(id);
        audit.log(admin, "Besondere Belohnung gelöscht", new Target("reward", id, special.title()), null, special, null);
    }

    private Special special(long id) {
        return rewards.find(id).orElseThrow(() -> ApiException.notFound("Diese Belohnung gibt es nicht mehr."));
    }
}
