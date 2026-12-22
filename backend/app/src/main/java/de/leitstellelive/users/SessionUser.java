package de.leitstellelive.users;

import java.io.Serializable;
import java.security.Principal;

/** Angemeldeter Benutzer in der Sitzung. {@code getName()} ist die ID und adressiert WebSocket-Nachrichten. */
public record SessionUser(long id, Role role) implements Principal, Serializable {

    @Override
    public String getName() {
        return Long.toString(id);
    }
}
