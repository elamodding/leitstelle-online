package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.alliances.AllianceBoard;
import de.leitstellelive.alliances.AllianceAdminService;
import de.leitstellelive.alliances.AllianceAdminService.Detail;
import de.leitstellelive.alliances.AllianceAds;
import de.leitstellelive.alliances.AllianceImages;
import de.leitstellelive.alliances.AllianceProjects;
import de.leitstellelive.alliances.AllianceRanks;
import de.leitstellelive.alliances.AllianceService.Profile;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.VehicleGrants;
import de.leitstellelive.alliances.WeeklyGoals;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.funds.FundsService;
import de.leitstellelive.missions.AllianceEvents;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.MediaType;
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

/** Verbünde verwalten. Ihre Gebäude ändert der {@link AssetController}, ihre Einsätze der {@link LiveController}. */
@RestController("adminAllianceController")
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin")
@Requires(Permission.ALLIANCES)
public class AllianceController {

    private static final String LINE = "\\P{Cntrl}*";
    private static final String LINES = "[\\P{Cntrl}\\n\\r\\t]*";
    private static final String CONTROL = "Steuerzeichen sind nicht erlaubt.";
    private static final String NAME = "Der Name muss 3 bis 40 Zeichen haben.";
    private static final String TAG = "Das Kürzel muss aus 2 bis 6 Buchstaben oder Ziffern bestehen.";

    /** @param leaderId nur beim Anlegen */
    record ProfileRequest(@NotBlank(message = NAME) @Size(min = 3, max = 40, message = NAME)
                          @Pattern(regexp = LINE, message = CONTROL) String name,
                          @NotNull(message = TAG) @Pattern(regexp = "[\\p{L}\\p{N}]{2,6}", message = TAG) String tag,
                          @NotNull(message = "Die Beschreibung fehlt.")
                          @Size(max = 1000, message = "Die Beschreibung darf höchstens 1000 Zeichen haben.")
                          @Pattern(regexp = LINES, message = CONTROL) String description,
                          @Size(max = 4000, message = "Die Regeln dürfen höchstens 4000 Zeichen haben.")
                          @Pattern(regexp = LINES, message = CONTROL) String rules,
                          @Size(max = 500, message = "Der Aushang darf höchstens 500 Zeichen haben.")
                          @Pattern(regexp = LINES, message = CONTROL) String notice, String color,
                          @Size(max = 80, message = "Das Motto darf höchstens 80 Zeichen haben.")
                          @Pattern(regexp = LINE, message = CONTROL) String motto,
                          @Size(max = 1000, message = "Die Begrüßung darf höchstens 1000 Zeichen haben.")
                          @Pattern(regexp = LINES, message = CONTROL) String welcome, Boolean applications, Long leaderId) {
        /** Die Längen gelten für den Namen, wie er gespeichert wird. */
        ProfileRequest {
            name = name == null ? null : name.strip();
            rules = rules == null ? "" : rules;
            notice = notice == null ? "" : notice;
        }
    }

    /** @param refund den Anteil für nicht gesendete Nachrichten zurück in die Kasse buchen */
    record StopAdRequest(boolean refund, @NotBlank(message = "Bitte gib eine Begründung an.")
                         @Size(max = 200, message = "Die Begründung darf höchstens 200 Zeichen haben.") String reason) {
    }

    record StageRequest(@Min(value = 0, message = "Die Stufe darf nicht negativ sein.") @Max(value = 20, message = "Mehr als 20 Stufen gibt es nicht.") int stage) {
    }

    record MemberRequest(@NotNull(message = "Der Spieler fehlt.") Long userId) {
    }

    /** @param radius in Metern */
    record EventRequest(@NotBlank(message = "Gib dem Event einen Namen.") @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                        @Pattern(regexp = LINE, message = CONTROL) String name,
                        @DecimalMin(value = "-90", message = "Ungültige Position.") @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                        @DecimalMin(value = "-180", message = "Ungültige Position.") @DecimalMax(value = "180", message = "Ungültige Position.") double lon,
                        int radius, int minutes) {
    }

    record RankRequest(@NotNull(message = "Der Rang fehlt.") Long rankId) {
    }

    /** @param amount positiv zum Gutschreiben, negativ zum Abziehen, bei {@code set} der neue Kassenstand */
    record TreasuryRequest(@Min(value = -1_000_000_000_000L, message = "Der Betrag ist zu hoch.")
                           @Max(value = 1_000_000_000_000L, message = "Der Betrag ist zu hoch.") long amount,
                           boolean set, @NotBlank(message = "Bitte gib eine Begründung an.")
                           @Size(max = 200, message = "Die Begründung darf höchstens 200 Zeichen haben.") String reason) {
    }

    record TaxRequest(@NotNull(message = "Die Abgabe fehlt.")
                      @Min(value = 0, message = "Die Abgabe muss zwischen 0 und 50 % liegen.")
                      @Max(value = 50, message = "Die Abgabe muss zwischen 0 und 50 % liegen.") Integer percent) {
    }

    record MergeRequest(@NotNull(message = "Der zweite Verbund fehlt.") Long sourceId) {
    }

    private final AllianceAdminService alliances;
    private final AllianceImages images;
    private final AllianceAds ads;
    private final AllianceEvents events;
    private final Memberships memberships;
    private final PlayerService players;
    private final AuditService audit;
    private final AllianceBoard board;
    private final FundsService funds;
    private final AllianceProjects projects;
    private final VehicleGrants grants;
    private final WeeklyGoals goals;

    AllianceController(AllianceAdminService alliances, AllianceImages images, AllianceAds ads, AllianceEvents events, Memberships memberships, PlayerService players,
                       AuditService audit, AllianceBoard board, FundsService funds, AllianceProjects projects, VehicleGrants grants, WeeklyGoals goals) {
        this.board = board;
        this.funds = funds;
        this.projects = projects;
        this.grants = grants;
        this.goals = goals;
        this.alliances = alliances;
        this.images = images;
        this.ads = ads;
        this.events = events;
        this.memberships = memberships;
        this.players = players;
        this.audit = audit;
    }

    @GetMapping("/alliances")
    List<AllianceAdminService.Row> list(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "ALL") AllianceAdminService.Filter filter,
                                        @RequestParam(defaultValue = "MEMBERS") AllianceAdminService.Sort sort, @RequestParam(defaultValue = "false") boolean ascending) {
        return alliances.list(q, Math.max(0, page), filter, sort, ascending);
    }

    /** So viele Verbünde trifft jede Auswahl der Liste. */
    @GetMapping("/alliances/counts")
    Map<AllianceAdminService.Filter, Long> counts(@RequestParam(defaultValue = "") String q) {
        return alliances.counts(q);
    }

    @GetMapping("/alliances/{id}")
    Detail detail(@PathVariable long id) {
        return alliances.find(id).orElseThrow(() -> ApiException.notFound("Verbund nicht gefunden."));
    }

    @PostMapping("/alliances")
    @Requires(Permission.ALLIANCES_EDIT)
    @Transactional
    public Map<String, Long> create(@AuthenticationPrincipal SessionUser admin,
                                    @Valid @RequestBody ProfileRequest body) {
        if (body.leaderId == null) {
            throw ApiException.badRequest("Wähle eine Leitung.");
        }
        players.account(body.leaderId);
        long id = alliances.create(body.name, body.tag, body.description, body.leaderId);
        audit.log(admin, "Verbund angelegt", new Target("alliance", id, body.name), body);
        return Map.of("id", id);
    }

    @PutMapping("/alliances/{id}")
    @Requires(Permission.ALLIANCES_EDIT)
    @Transactional
    public void update(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                       @Valid @RequestBody ProfileRequest body) {
        Detail before = detail(id);
        Profile after = new Profile(body.name, body.tag, body.description, body.rules, body.color, body.motto, body.welcome,
                body.applications);
        alliances.update(id, after, body.notice);
        audit.log(admin, "Verbund geändert", target(before), null, Map.of("profile", new Profile(before.name(), before.tag(),
                before.description(), before.rules(), before.color(), before.motto(), before.welcome(), before.applications()),
                "notice", before.notice()), Map.of("profile", after, "notice", body.notice));
    }

    /** Alle Ränge auf einmal, von oben nach unten. */
    @PutMapping("/alliances/{id}/ranks")
    @Requires(Permission.ALLIANCES_EDIT)
    @Transactional
    public void ranks(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody AllianceRanks.Request body) {
        Detail before = detail(id);
        alliances.setRanks(id, body);
        audit.log(admin, "Verbundsränge geändert", target(before), null, before.ranks(), detail(id).ranks());
    }

    @PostMapping(value = "/alliances/{id}/images/{kind}", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    @Requires(Permission.ALLIANCES_EDIT)
    void upload(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable AllianceImages.Kind kind,
                       @RequestBody byte[] body) {
        Detail alliance = detail(id);
        images.uploadByTeam(id, kind, admin.id(), body, () -> audit.log(admin, "Verbundsbild ersetzt", target(alliance), Map.of("kind", kind)));
    }

    @DeleteMapping("/alliances/{id}/images/{kind}")
    @Requires(Permission.ALLIANCES_EDIT)
    @Transactional
    public void removeImage(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable AllianceImages.Kind kind) {
        Detail alliance = detail(id);
        images.removeByTeam(id, kind);
        audit.log(admin, "Verbundsbild entfernt", target(alliance), Map.of("kind", kind));
    }

    /** Wer schon in einem anderen Verbund ist, wechselt dabei. */
    @PostMapping("/alliances/{id}/members")
    @Requires({Permission.ALLIANCES_MEMBERS, Permission.PLAYERS_EDIT})
    @Transactional
    public void addMember(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                          @Valid @RequestBody MemberRequest body) {
        var player = players.account(body.userId);
        alliances.addMember(id, body.userId);
        audit.log(admin, "Mitglied aufgenommen", target(detail(id)), Map.of("userId", body.userId,
                "name", player.name()));
    }

    @PutMapping("/players/{userId}/rank")
    @Requires({Permission.ALLIANCES_MEMBERS, Permission.PLAYERS_EDIT})
    @Transactional
    public void rank(@AuthenticationPrincipal SessionUser admin, @PathVariable long userId,
                     @Valid @RequestBody RankRequest body) {
        var before = memberships.require(userId);
        alliances.setRank(userId, body.rankId);
        audit.log(admin, "Rang geändert", target(detail(before.allianceId())), null,
                Map.of("userId", userId, "rank", before.rank().name()),
                Map.of("userId", userId, "name", players.account(userId).name(), "rank",
                        memberships.require(userId).rank().name()));
    }

    @DeleteMapping("/players/{userId}/alliance")
    @Requires({Permission.ALLIANCES_MEMBERS, Permission.PLAYERS_EDIT})
    @Transactional
    public void removeMember(@AuthenticationPrincipal SessionUser admin, @PathVariable long userId) {
        Detail alliance = detail(memberships.require(userId).allianceId());
        alliances.removeMember(userId);
        audit.log(admin, "Mitglied entfernt", target(alliance), Map.of("userId", userId,
                "name", players.account(userId).name()));
    }

    @PostMapping("/alliances/{id}/treasury")
    @Requires(Permission.ALLIANCES_MONEY)
    @Transactional
    public void treasury(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                         @Valid @RequestBody TreasuryRequest body) {
        // Vor dem Lesen sperren, sonst passt der Unterschied beim Setzen nicht.
        memberships.lockAlliance(id);
        Detail before = detail(id);
        long amount = body.set ? body.amount - before.treasury() : body.amount;
        if (before.treasury() + amount < 0) {
            throw ApiException.conflict("In der Kasse sind nur " + before.treasury() + " Credits.");
        }
        alliances.book(id, amount, body.reason.trim());
        audit.log(admin, "Verbandskasse gebucht", target(before), body.reason, before.treasury(),
                before.treasury() + amount);
    }

    /** Werbung aller Verbünde auf Discord. */
    @GetMapping("/alliance-ads")
    public List<AllianceAds.Ad> ads() {
        return ads.all();
    }

    @PostMapping("/alliance-ads/{id}/stop")
    @Requires(Permission.ALLIANCES_EDIT)
    @Transactional
    public void stopAd(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody StopAdRequest body) {
        AllianceAds.Ad ad = ads.stopByTeam(id, body.refund);
        audit.log(admin, "Verbandswerbung beendet", new Target("alliance", ad.allianceId(), ad.alliance()),
                body.reason, Map.of("sent", ad.sent(), "total", ad.total(), "text", ad.text()), Map.of("refund", body.refund));
    }

    @GetMapping("/alliances/{id}/events")
    public AllianceEvents.Overview events(@PathVariable long id) {
        detail(id);
        return events.ofAlliance(id);
    }

    @PostMapping("/alliances/{id}/events")
    @Requires(Permission.ALLIANCES_EDIT)
    public AllianceEvents.Overview startEvent(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody EventRequest body) {
        Detail alliance = detail(id);
        events.startByTeam(id, admin.id(), new AllianceEvents.Plan(body.name, new LatLon(body.lat, body.lon), body.radius, body.minutes));
        audit.log(admin, "Verbandsevent gestartet", target(alliance), Map.of("name", body.name, "lat", body.lat, "lon", body.lon, "radius", body.radius,
                "minutes", body.minutes));
        return events.ofAlliance(id);
    }

    @DeleteMapping("/alliances/{id}/events/running")
    @Requires(Permission.ALLIANCES_EDIT)
    @Transactional
    public AllianceEvents.Overview stopEvent(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Detail alliance = detail(id);
        audit.log(admin, "Verbandsevent beendet", target(alliance), Map.of("name", events.stopFor(id).name()));
        return events.ofAlliance(id);
    }

    /** Projekte, Zuschüsse und Wochenziele, wie sie die Mitglieder sehen. */
    @GetMapping("/alliances/{id}/funds")
    public FundsService.View funds(@PathVariable long id) {
        detail(id);
        return funds.ofAlliance(id);
    }

    @PutMapping("/alliances/{id}/funds/projects/{kind}")
    @Requires(Permission.ALLIANCES_MONEY)
    @Transactional
    public void stage(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable AllianceProjects.Kind kind,
                      @Valid @RequestBody StageRequest body) {
        Detail alliance = detail(id);
        int before = projects.of(id).stream().filter(p -> p.kind() == kind).findFirst().orElseThrow().stage();
        projects.setStage(id, kind, body.stage);
        audit.log(admin, "Verbandsprojekt geändert", target(alliance), null, Map.of("project", kind.label(), "stage", before),
                Map.of("project", kind.label(), "stage", body.stage));
    }

    /** Lehnt einen offenen Antrag ab oder nimmt eine Zusage zurück, das Geld geht wieder in die Kasse. */
    @DeleteMapping("/alliances/{id}/funds/grants/{grant}")
    @Requires(Permission.ALLIANCES_MONEY)
    @Transactional
    public void cancelGrant(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable long grant) {
        Detail alliance = detail(id);
        if (grants.find(grant).filter(g -> g.allianceId() == id).isEmpty()) {
            throw ApiException.notFound("Diesen Antrag gibt es nicht.");
        }
        VehicleGrants.Grant ended = grants.cancel(grant);
        audit.log(admin, "Zuschuss beendet", target(alliance), Map.of("userId", ended.userId(), "vehicle", ended.vehicle(), "amount", ended.amount()));
    }

    @DeleteMapping("/alliances/{id}/funds/goals/{goal}")
    @Requires(Permission.ALLIANCES_MONEY)
    @Transactional
    public void cancelGoal(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable long goal) {
        Detail alliance = detail(id);
        WeeklyGoals.Goal ended = goals.abort(goal, id);
        audit.log(admin, "Wochenziel beendet", target(alliance), Map.of("goal", ended.label(), "pool", ended.pool()));
    }

    /** Termine, Umfragen und Themen des Forums, damit das Team nachsehen kann, wenn sich jemand beschwert. */
    @GetMapping("/alliances/{id}/board")
    AllianceBoard.View board(@PathVariable long id) {
        detail(id);
        return board.ofAlliance(id);
    }

    @GetMapping("/alliances/{id}/board/topics/{topic}")
    List<AllianceBoard.Post> posts(@PathVariable long id, @PathVariable long topic) {
        detail(id);
        return board.postsFor(id, topic);
    }

    /** @param kind dates, polls, topics oder posts */
    @DeleteMapping("/alliances/{id}/board/{kind}/{item}")
    @Requires(Permission.ALLIANCES_EDIT)
    @Transactional
    public AllianceBoard.View removeFromBoard(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable String kind, @PathVariable long item) {
        Detail alliance = detail(id);
        String text = board.removeAsTeam(id, kind, item);
        audit.log(admin, "Beitrag im Verbund gelöscht", target(alliance), Map.of("kind", kind, "text", text));
        return board.ofAlliance(id);
    }

    @PutMapping("/alliances/{id}/tax")
    @Requires(Permission.ALLIANCES_MONEY)
    @Transactional
    public void tax(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                    @Valid @RequestBody TaxRequest body) {
        Detail before = detail(id);
        alliances.setTax(id, body.percent);
        audit.log(admin, "Abgabe geändert", target(before), null, before.taxPercent(), body.percent);
    }

    @DeleteMapping("/alliances/{id}")
    @Requires(Permission.ALLIANCES_DELETE)
    @Transactional
    public void dissolve(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Detail before = detail(id);
        alliances.dissolve(id);
        audit.log(admin, "Verbund aufgelöst", target(before), null, summary(before), null);
    }

    /** Überführt den Verbund {@code sourceId} in diesen. */
    @PostMapping("/alliances/{id}/merge")
    @Requires(Permission.ALLIANCES_DELETE)
    @Transactional
    public void merge(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                      @Valid @RequestBody MergeRequest body) {
        Detail target = detail(id);
        Detail source = detail(body.sourceId);
        alliances.merge(id, body.sourceId);
        audit.log(admin, "Verbünde zusammengelegt", target(target), source.name(), summary(source), null);
    }

    private static Map<String, Object> summary(Detail alliance) {
        return Map.of("id", alliance.id(), "name", alliance.name(), "treasury", alliance.treasury(),
                "memberIds", alliance.members().stream().map(m -> m.id()).toList());
    }

    private static Target target(Detail alliance) {
        return new Target("alliance", alliance.id(), alliance.name());
    }
}
