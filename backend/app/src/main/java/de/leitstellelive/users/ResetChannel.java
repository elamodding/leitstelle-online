package de.leitstellelive.users;

/** Weg, auf dem ein Spieler seinen Code für ein neues Passwort bekommt. */
public interface ResetChannel {

    /** @param minutes so lange gilt der Code */
    record Message(long userId, String name, String email, String code, long minutes) {
    }

    /** Name in der Schnittstelle, zum Beispiel {@code MAIL}. */
    String key();

    /** Eingerichtet und zurzeit nutzbar. */
    boolean available();

    /** Schickt den Code, wenn dieser Spieler so erreichbar ist. Fehler behandelt der Aufrufer. */
    void send(Message message);
}
