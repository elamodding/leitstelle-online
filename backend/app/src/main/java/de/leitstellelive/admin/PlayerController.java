package de.leitstellelive.admin;

import static de.leitstellelive.admin.Permission.PLAYERS_ACCOUNT;
import static de.leitstellelive.admin.Permission.PLAYERS_DELETE;
import static de.leitstellelive.admin.Permission.PLAYERS_LOGIN;
import static de.leitstellelive.admin.Permission.PLAYERS_MESSAGE;
import static de.leitstellelive.admin.Permission.PLAYERS_MONEY;
import static de.leitstellelive.admin.Permission.PLAYERS_RANK;
import static de.leitstellelive.admin.Permission.PLAYERS_VIEW;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.PlayerService.Account;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.devices.DeviceData;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.insights.PlayerMoney;
import de.leitstellelive.system.ExactRoutes;
import de.leitstellelive.system.SnapshotService;
import de.leitstellelive.system.Snapshots;
import de.leitstellelive.social.SocialAccounts;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Spieler suchen, ansehen und ihr Konto verwalten. Gebäude und Fahrzeuge stehen im {@link AssetController}. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/players")
public class PlayerController {

    private static final long MAX_AMOUNT = 1_000_000_000_000L;

    /** ADD bucht {@code amount} dazu, SUBTRACT zieht ihn ab, SET setzt den Kontostand. */
    enum Mode { ADD, SUBTRACT, SET }

    record MoneyRequest(@NotNull(message = "Die Buchungsart fehlt.") Mode mode,
                        @PositiveOrZero(message = "Der Betrag darf nicht negativ sein.")
                        @Max(value = MAX_AMOUNT, message = "Der Betrag ist zu hoch.") long amount,
                        @NotBlank(message = "Bitte gib eine Begründung an.")
                        @Size(max = 200, message = "Die Begründung darf höchstens 200 Zeichen haben.") String reason) {
    }

    record RankPointsRequest(@PositiveOrZero(message = "Punkte können nicht negativ sein.")
                             @Max(value = 1_000_000_000_000L, message = "So viele Punkte gibt es nicht.") long points,
                             @NotBlank(message = "Bitte gib eine Begründung an.")
                             @Size(max = 200, message = "Die Begründung darf höchstens 200 Zeichen haben.") String reason) {
    }

    /** @param bannedUntil Zeitpunkt, bei dauerhafter Sperre {@link UserService#FOREVER} */
    record RestrictRequest(Instant bannedUntil,
                           @Size(max = 300, message = "Die Begründung ist zu lang.") String banReason,
                           Instant mutedUntil,
                           @NotNull(message = "Die Notizen fehlen.")
                           @Size(max = 5000, message = "Die Notizen sind zu lang.") String notes,
                           Restrictions before) {
    }

    /** Stand, von dem die Bearbeitung ausging. Weicht er vom gespeicherten ab, wird sie abgelehnt. */
    record Restrictions(Instant bannedUntil, String banReason, Instant mutedUntil, String notes) {

        static Restrictions of(Account a) {
            return new Restrictions(a.bannedUntil(), a.banReason(), a.mutedUntil(), a.notes());
        }
    }

    record LoginRequest(@NotNull(message = "Der Name fehlt.") @Pattern(regexp = "[\\p{L}\\p{N}_.-]{3,24}",
            message = "Der Name braucht 3 bis 24 Zeichen: Buchstaben, Ziffern, Punkt, Binde- oder Unterstrich.")
                        String name,
                        @Email(message = "Die E-Mail-Adresse ist ungültig.")
                        @Size(max = 200, message = "Die E-Mail-Adresse ist zu lang.") String email) {
    }

    record SocialRequest(boolean social) {
    }

    record MessageRequest(@NotBlank(message = "Der Betreff fehlt.")
                          @Size(max = 100, message = "Der Betreff ist zu lang.") String title,
                          @NotBlank(message = "Der Text fehlt.")
                          @Size(max = 4000, message = "Der Text ist zu lang.") String text) {
    }

    private final PlayerService players;
    private final UserService users;
    private final EconomyService economy;
    private final InboxService inbox;
    private final SnapshotService snapshots;
    private final ExactRoutes routes;
    private final Snapshots gate;
    private final AuditService audit;
    private final SocialAccounts social;
    private final PlayerMoney money;
    private final DeviceData devices;

    PlayerController(PlayerService players, UserService users, EconomyService economy, InboxService inbox,
                     SnapshotService snapshots, ExactRoutes routes, Snapshots gate, AuditService audit, SocialAccounts social, PlayerMoney money, DeviceData devices) {
        this.players = players;
        this.users = users;
        this.economy = economy;
        this.inbox = inbox;
        this.snapshots = snapshots;
        this.routes = routes;
        this.gate = gate;
        this.audit = audit;
        this.social = social;
        this.money = money;
        this.devices = devices;
    }

    @GetMapping
    @Requires(PLAYERS_VIEW)
    List<PlayerService.Row> search(@RequestParam(defaultValue = "") String q,
                                   @RequestParam(defaultValue = "0") @Min(0) int page,
                                   @RequestParam(defaultValue = "ALL") PlayerService.Filter filter,
                                   @RequestParam(defaultValue = "SEEN") PlayerService.Sort sort, @RequestParam(defaultValue = "false") boolean ascending) {
        return players.search(q, Math.max(0, page), filter, sort, ascending);
    }

    /** So viele Spieler trifft jede Auswahl der Liste. */
    @GetMapping("/counts")
    @Requires(PLAYERS_VIEW)
    Map<PlayerService.Filter, Long> counts(@RequestParam(defaultValue = "") String q) {
        return players.counts(q);
    }

    @GetMapping("/{id}")
    @Requires(PLAYERS_VIEW)
    PlayerService.Detail detail(@PathVariable long id) {
        return players.detail(id);
    }

    @GetMapping("/{id}/transactions")
    @Requires(PLAYERS_VIEW)
    List<EconomyService.Entry> transactions(@PathVariable long id, @RequestParam(defaultValue = "9223372036854775807") long before,
                                            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int sign) {
        return economy.statement(id, before, q, sign);
    }

    /** Einnahmen und Ausgaben der letzten Tage, geordnet nach Herkunft. */
    @GetMapping("/{id}/balance")
    @Requires(PLAYERS_VIEW)
    PlayerMoney.Balance balance(@PathVariable long id) {
        return money.of(id);
    }

    /** Technische Daten seiner Geräte, soweit er das erlaubt hat. */
    @GetMapping("/{id}/devices")
    @Requires(PLAYERS_VIEW)
    DeviceData.TeamState devices(@PathVariable long id) {
        return devices.forTeam(id);
    }

    /** Fragt noch einmal, ob das Spiel sie speichern darf: sofort, wenn er spielt, sonst beim nächsten Besuch. */
    @PostMapping("/{id}/devices/question")
    @Requires(PLAYERS_MESSAGE)
    @Transactional
    public DeviceData.TeamState askForDevices(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Account account = players.account(id);
        devices.request(id);
        audit.log(admin, "Frage nach technischen Daten gesendet", target(account), null);
        return devices.forTeam(id);
    }

    /** Spielstand wie ihn der Spieler sieht, für „Als Spieler ansehen“. Geflüstertes bleibt privat. */
    @GetMapping("/{id}/state")
    @Requires(PLAYERS_VIEW)
    ResponseEntity<byte[]> state(@PathVariable long id) {
        return gate.answer(() -> snapshots.withoutWhispers(id));
    }

    /** Genaue Strecken dazu, für die Fahrzeuge, die der Spieler auf seiner Karte sieht. */
    @GetMapping("/{id}/routes")
    @Requires(PLAYERS_VIEW)
    List<ExactRoutes.Exact> routes(@PathVariable long id, ExactRoutes.Ask ask) {
        return routes.of(id, ask);
    }

    @PostMapping("/{id}/money")
    @Requires(PLAYERS_MONEY)
    @Transactional
    public Account money(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                         @Valid @RequestBody MoneyRequest body) {
        players.lock(id);
        Account before = manage(admin, id);
        long amount = switch (body.mode) {
            case ADD -> body.amount;
            case SUBTRACT -> -body.amount;
            case SET -> body.amount - before.credits();
        };
        players.bookCredits(id, amount, body.reason);
        Account after = players.account(id);
        audit.log(admin, "Credits gebucht", target(before), body.reason, before.credits(), after.credits());
        return after;
    }

    @PutMapping("/{id}/rank-points")
    @Requires(PLAYERS_RANK)
    @Transactional
    public Account rankPoints(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                              @Valid @RequestBody RankPointsRequest body) {
        players.lock(id);
        Account before = manage(admin, id);
        players.setRankPoints(id, body.points);
        Account after = players.account(id);
        audit.log(admin, "Rangpunkte geändert", target(before), body.reason, before.rankPoints(), after.rankPoints());
        return after;
    }

    @PutMapping("/{id}/social")
    @Requires(PLAYERS_RANK)
    @Transactional
    public Account social(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody SocialRequest body) {
        Account before = manage(admin, id);
        if (before.social() == body.social) {
            return before;
        }
        social.mark(id, body.social);
        audit.log(admin, body.social ? "Social-Media-Account eingeschaltet" : "Social-Media-Account ausgeschaltet", target(before), null);
        return players.account(id);
    }

    @PutMapping("/{id}/account")
    @Requires(PLAYERS_ACCOUNT)
    @Transactional
    public Account restrict(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                            @Valid @RequestBody RestrictRequest body) {
        players.lock(id);
        Account before = manage(admin, id);
        if (body.before != null && !body.before.equals(Restrictions.of(before))) {
            throw ApiException.conflict("Jemand anders hat das Konto gerade geändert. Lade die Seite neu.");
        }
        if (body.bannedUntil != null && id == admin.id()) {
            throw ApiException.conflict("Dich selbst kannst du nicht sperren.");
        }
        if (id == admin.id() && admin.role() != Role.OWNER && !Objects.equals(body.mutedUntil, before.mutedUntil())) {
            throw ApiException.conflict("Über dich selbst entscheidet jemand anderes.");
        }
        players.restrict(id, body.bannedUntil, body.bannedUntil == null || body.banReason == null
                || body.banReason.isBlank() ? null : body.banReason.trim(), body.mutedUntil, body.notes.trim());
        Account after = players.account(id);
        audit.log(admin, "Konto geändert", target(before), body.banReason, restrictions(before), restrictions(after));
        return after;
    }

    private static Map<String, Object> restrictions(Account a) {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("bannedUntil", a.bannedUntil());
        result.put("mutedUntil", a.mutedUntil());
        result.put("notes", a.notes());
        return result;
    }

    @PutMapping("/{id}/login")
    @Requires(PLAYERS_LOGIN)
    @Transactional
    public Account login(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                         @Valid @RequestBody LoginRequest body) {
        Account before = manage(admin, id);
        players.rename(id, body.name, body.email);
        audit.log(admin, "Zugangsdaten geändert", target(before), null,
                Map.of("name", before.name(), "email", before.email() == null ? "" : before.email()), body);
        return players.account(id);
    }

    /** Erzeugt ein neues Passwort, das nur diese Antwort enthält. Das Team gibt es dem Spieler weiter. */
    @PostMapping("/{id}/password")
    @Requires(PLAYERS_LOGIN)
    @Transactional
    public Map<String, String> password(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Account account = manage(admin, id);
        String password = Passwords.create();
        users.setPassword(id, password);
        audit.log(admin, "Neues Passwort erzeugt", target(account), null);
        return Map.of("password", password);
    }

    @PostMapping("/{id}/messages")
    @Requires(PLAYERS_MESSAGE)
    @Transactional
    public void message(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                        @Valid @RequestBody MessageRequest body) {
        Account account = players.account(id);
        inbox.send(id, body.title, body.text);
        audit.log(admin, "Nachricht gesendet", target(account), body);
    }

    @DeleteMapping("/{id}")
    @Requires(PLAYERS_DELETE)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Account account = manage(admin, id);
        if (id == admin.id()) {
            throw ApiException.conflict("Dein eigenes Konto kannst du hier nicht löschen.");
        }
        players.delete(id);
        // Nach einer Löschung bleibt nur die Nummer, keine persönlichen Angaben.
        audit.log(admin, "Konto gelöscht", new Target("player", id, null), Map.of("role", account.role()));
        audit.forget(id);
    }

    private Account manage(SessionUser admin, long id) {
        Account account = players.account(id);
        AdminAccess.requireRankOver(admin, id, account.role());
        return account;
    }

    static Target target(Account account) {
        return new Target("player", account.id(), account.name());
    }
}
