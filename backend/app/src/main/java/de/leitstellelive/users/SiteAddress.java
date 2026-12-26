package de.leitstellelive.users;

import java.util.Optional;

/** Adresse des Spiels von außen, ohne Schrägstrich am Ende. */
public interface SiteAddress {

    /** Wartet nie. Leer, solange sie nicht bekannt ist. */
    Optional<String> known();
}
