package de.leitstellelive.admin;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.Verified;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Rechte der Teamrollen und Gültigkeit der Zwei-Faktor-Anmeldung. */
@Service
public class AdminAccess {

    /** Sitzungswert mit dem Zeitpunkt (Millisekunden) der letzten Bestätigung durch den zweiten Faktor. */
    public static final String VERIFIED_AT = Verified.KEY;

    private final JdbcClient db;

    AdminAccess(JdbcClient db) {
        this.db = db;
    }

    /** @param verifiedAt Sitzungswert {@link #VERIFIED_AT} */
    public static boolean isVerified(Object verifiedAt) {
        return Verified.valid(verifiedAt);
    }

    public Set<Permission> permissions(Role role) {
        if (role == Role.OWNER) {
            return EnumSet.allOf(Permission.class);
        }
        Set<Permission> result = EnumSet.noneOf(Permission.class);
        db.sql("SELECT permission FROM role_permissions WHERE role = :role").param("role", role.name())
                .query(String.class).list().forEach(p -> result.add(Permission.valueOf(p)));
        return result;
    }

    public boolean may(Role role, Permission permission) {
        return permissions(role).contains(permission);
    }

    /** Ob dieser Rang einen neuen Eintrag der Moderation auch bearbeiten darf und nicht nur ansehen. */
    public boolean handles(Role role, ModerationNews.Kind kind) {
        return may(role, switch (kind) {
            case MESSAGE_REPORT, PROFILE_REPORT, FORUM_REPORT -> Permission.MODERATION_REPORTS;
            default -> Permission.MODERATION_REVIEW;
        });
    }

    Map<Role, Set<Permission>> all() {
        Map<Role, Set<Permission>> result = new EnumMap<>(Role.class);
        for (Role role : Role.values()) {
            if (role.isStaff()) {
                result.put(role, permissions(role));
            }
        }
        return result;
    }

    /** Wer die Rolle hat, meldet sich danach neu an. Fehlende Rechte zum Ansehen kommen dazu. Offene Live-Verbindungen verlieren so entzogene Rechte. */
    @Transactional
    void setPermissions(Role role, Collection<Permission> permissions) {
        if (!role.isStaff() || role == Role.OWNER) {
            throw ApiException.badRequest("Die Rechte dieser Rolle sind fest.");
        }
        db.sql("DELETE FROM role_permissions WHERE role = :role").param("role", role.name()).update();
        for (Permission p : Permission.complete(permissions)) {
            db.sql("INSERT INTO role_permissions VALUES (:role, :permission)").param("role", role.name())
                    .param("permission", p.name()).update();
        }
        db.sql("UPDATE users SET session_version = session_version + 1 WHERE role = :role")
                .param("role", role.name()).update();
    }

    /** Nur der Owner darf Gleich- und Höherrangige verwalten, das eigene Konto ausgenommen. */
    static void requireRankOver(SessionUser admin, long targetId, Role target) {
        if (admin.role() != Role.OWNER && admin.id() != targetId && target.ordinal() >= admin.role().ordinal()) {
            throw ApiException.forbidden("Dieses Konto darf nur der Owner ändern.");
        }
    }
}
