package de.leitstellelive.users;

import java.io.Serializable;
import java.security.Principal;

/**
 * Angemeldeter Benutzer in der Sitzung. {@code getName()} ist die ID und adressiert WebSocket-Nachrichten.
 * {@code version} ist der Stand von Passwort und Rolle bei der Anmeldung (siehe SessionCheckFilter).
 */
public record SessionUser(long id, Role role, int version) implements Principal, Serializable {

    @Override
    public String getName() {
        return Long.toString(id);
    }
}
