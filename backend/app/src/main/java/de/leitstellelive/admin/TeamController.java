package de.leitstellelive.admin;

import org.springframework.context.ApplicationEventPublisher;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.admin.AuditService.Entry;
import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Teammitglieder, Rollenrechte und Audit-Log. Rollen und Rechte ändert nur der Owner. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin")
class TeamController {

    /** @param needs Recht zum Ansehen, ohne das dieses nichts nützt, {@code null} ohne */
    record PermissionInfo(Permission key, String area, Permission needs, String label, String hint) {
    }

    /** @param devices gemerkte Geräte, auf denen der Admin-Bereich ohne Code aufgeht */
    record StaffMember(long id, String name, Role role, boolean secondFactor, Instant lastSeen, int devices) {
    }

    record Team(List<PermissionInfo> permissions, Map<Role, Set<Permission>> roles, List<StaffMember> members,
                List<RankService.StaffRank> ranks) {
    }

    record PermissionsRequest(@NotNull(message = "Die Rechte fehlen.") Set<Permission> permissions) {
    }

    record LookRequest(@NotNull(message = "Der Name fehlt.") String name, @NotNull(message = "Die Farbe fehlt.") String color) {
    }

    record RoleRequest(@NotNull(message = "Die Rolle fehlt.") Role role) {
    }

    record MemberRequest(@Valid @NotNull(message = "Name und E-Mail-Adresse fehlen.") PlayerController.LoginRequest login,
                         @NotNull(message = "Die Rolle fehlt.") Role role) {
    }

    /** @param password nur in dieser Antwort enthalten */
    record NewMember(long id, String password) {
    }

    private final JdbcClient db;
    private final AdminAccess access;
    private final AuditService audit;
    private final UserService users;
    private final RankService ranks;
    private final Memberships memberships;
    private final ApplicationEventPublisher events;
    private final AdminDevices devices;

    TeamController(JdbcClient db, AdminAccess access, AuditService audit, UserService users, RankService ranks, Memberships memberships,
                   ApplicationEventPublisher events, AdminDevices devices) {
        this.devices = devices;
        this.db = db;
        this.access = access;
        this.audit = audit;
        this.users = users;
        this.ranks = ranks;
        this.memberships = memberships;
        this.events = events;
    }

    @GetMapping("/team")
    @Requires
    Team team() {
        Map<Long, Integer> remembered = devices.counts();
        return new Team(Arrays.stream(Permission.values()).map(p -> new PermissionInfo(p, p.area().label(), p.needs(), p.label(), p.hint())).toList(),
                access.all(), db.sql("SELECT id, name, role, totp_secret IS NOT NULL, last_seen FROM users "
                        + "WHERE role <> 'PLAYER' ORDER BY lower(name)")
                .query((rs, i) -> new StaffMember(rs.getLong(1), rs.getString(2), Role.valueOf(rs.getString(3)),
                        rs.getBoolean(4), Sql.instant(rs, "last_seen"), remembered.getOrDefault(rs.getLong(1), 0))).list(), ranks.staff());
    }

    /** Name und Farbe eines Teamrangs, auch für Discord und die Anzeige im Spiel. */
    @PutMapping("/team/roles/{role}/look")
    @Requires
    @Transactional
    public RankService.StaffRank look(@AuthenticationPrincipal SessionUser admin, @PathVariable Role role,
                                      @Valid @RequestBody LookRequest body) {
        RankService.StaffRank before = ranks.staff(role);
        RankService.StaffRank after = ranks.saveStaff(role, body.name, body.color);
        audit.log(admin, "Teamrang umbenannt", new Target("role", role, role.name()), null, before, after);
        return after;
    }

    /** Legt ein Konto mit Teamrolle an. Das erzeugte Passwort gibt der Owner weiter. */
    @PostMapping("/team/members")
    @Requires
    @Transactional
    public NewMember create(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody MemberRequest body) {
        if (body.role == Role.PLAYER) {
            throw ApiException.badRequest("Spieler registrieren sich selbst.");
        }
        if (body.login.email() == null || body.login.email().isBlank()) {
            throw ApiException.badRequest("Die E-Mail-Adresse fehlt.");
        }
        String password = Passwords.create();
        long id = users.register(body.login.name(), body.login.email(), password, body.role).id();
        audit.log(admin, "Teamkonto angelegt", new Target("player", id, body.login.name()), null, null, body.role);
        return new NewMember(id, password);
    }

    @PutMapping("/team/roles/{role}")
    @Requires
    @Transactional
    public void permissions(@AuthenticationPrincipal SessionUser admin, @PathVariable Role role,
                            @Valid @RequestBody PermissionsRequest body) {
        Set<Permission> before = access.permissions(role);
        access.setPermissions(role, body.permissions);
        audit.log(admin, "Rechte geändert", new Target("role", role, role.name()), null, before, access.permissions(role));
    }

    @PutMapping("/players/{id}/role")
    @Requires
    @Transactional
    public void role(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                     @Valid @RequestBody RoleRequest body) {
        if (id == admin.id()) {
            throw ApiException.conflict("Die eigene Rolle kannst du nicht ändern.");
        }
        var before = users.profile(id);
        users.setRole(id, body.role);
        // Das Schild am Namen sehen die anderen im Verbund.
        memberships.of(id).ifPresent(m -> events.publishEvent(new AllianceChanged(m.allianceId())));
        audit.log(admin, "Rolle geändert", new Target("player", id, before.name()), null, before.role(), body.role);
    }

    /** Für ein verlorenes Gerät. Beim nächsten Besuch wird die App neu eingerichtet. */
    @DeleteMapping("/players/{id}/second-factor")
    @Requires
    @Transactional
    public void resetSecondFactor(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        users.resetSecondFactor(id);
        audit.log(admin, "Zweiter Faktor zurückgesetzt", new Target("player", id, users.profile(id).name()), null);
    }

    /** Meldet dieses Teammitglied auch überall ab, denn auf einem verlorenen Gerät kann der Admin-Bereich noch offen sein. */
    @DeleteMapping("/team/{id}/devices")
    @Requires
    @Transactional
    public void forgetDevices(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        devices.forget(admin, id, null);
        users.signOut(id);
    }

    @GetMapping("/audit")
    @Requires(Permission.AUDIT)
    List<Entry> audit(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "") String type,
                      @RequestParam(defaultValue = "") String target,
                      @RequestParam(defaultValue = "9223372036854775807") long before) {
        return audit.search(q, type, target, before);
    }

    /** @param days nur Einträge, die älter als so viele Tage sind, 0 = alle */
    @DeleteMapping("/audit")
    @Requires
    Map<String, Integer> clear(@AuthenticationPrincipal SessionUser admin, @RequestParam int days) {
        if (days < 0 || days > 3650) {
            throw ApiException.badRequest("Wähle 0 für alle Einträge oder ein Alter bis 3650 Tage.");
        }
        return Map.of("count", audit.clear(admin, days));
    }
}
