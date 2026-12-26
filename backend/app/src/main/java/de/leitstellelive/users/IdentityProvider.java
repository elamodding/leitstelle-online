package de.leitstellelive.users;

import java.io.Serializable;
import java.util.Optional;

/** Anbieter, der einem Spieler bestätigt, wer er ist. */
public interface IdentityProvider {

    /**
     * @param subject unveränderliche Kennung beim Anbieter
     * @param name    Anzeigename beim Anbieter
     * @param email   vom Anbieter bestätigte Adresse, {@code null} ohne
     */
    record Identity(String provider, String subject, String name, String email) implements Serializable {
    }

    /** Name in Schnittstelle und Datenbank, zum Beispiel {@code GOOGLE}. */
    String key();

    /** Name für Texte. */
    String label();

    /** Eingerichtet, eingeschaltet und zurzeit nutzbar. */
    boolean ready();

    /** Seite des Anbieters, auf der der Spieler zustimmt. */
    String page(String nonce);

    /** Tauscht den Code gegen die Person. Fragt den Anbieter und gehört deshalb nicht in eine Transaktion. */
    Optional<Identity> identify(String code);

    /** Lehnt ein neues Konto ab, wenn diese Person auf anderem Weg schon eins hat. */
    default void checkNew(Identity identity) {
    }

    /** Gerade ist für diese Person ein neues Konto entstanden. */
    default void registered(long userId, Identity identity) {
    }
}
