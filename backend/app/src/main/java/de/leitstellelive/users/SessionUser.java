package de.leitstellelive.users;

import java.io.Serializable;
import java.security.Principal;

/**
 * Angemeldeter Benutzer in der Sitzung. {@code getName()} ist die ID und adressiert WebSocket-Nachrichten.
 * {@code version} ist der Stand von Passwort und Rolle bei der Anmeldung (siehe SessionCheckFilter).
 *
 * @param owner Social-Media-Konto, zu dem diese temporäre Sitzung gehört, sonst {@code null}
 */
public record SessionUser(long id, Role role, int version, Long owner) implements Principal, Serializable {

    public SessionUser(long id, Role role, int version) {
        this(id, role, version, null);
    }

    @Override
    public String getName() {
        return Long.toString(id);
    }
}
