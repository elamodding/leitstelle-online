package de.leitstellelive.alliances;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

/**
 * Rang in einem Verbund. Jeder Verbund legt seine Ränge selbst fest (siehe {@link AllianceRanks}).
 *
 * @param position 0 ist die Leitung, größere Zahlen stehen darunter
 */
public record Rank(long id, String name, String color, int position, Kind kind, List<Right> rights) {

    public enum Kind {
        /** Steht immer oben, darf alles und gehört genau einem Mitglied. */
        LEADER,
        CUSTOM,
        /** Steht immer unten, damit fängt jedes neue Mitglied an. */
        MEMBER
    }

    public enum Right {
        /** Name, Kürzel, Beschreibung, Regeln, Logo und Banner ändern. */
        PROFILE,
        /** Mitteilung der Leitung ändern. */
        NOTICE,
        /** Bewerbungen bearbeiten, einladen, Mitglieder entfernen. */
        MEMBERS,
        /** Ränge vergeben. Welche es gibt, bestimmt allein die Leitung. */
        RANKS,
        /** Abgabe festlegen, alle Verbundsgebäude bauen und erweitern. */
        FINANCE,
        /** Schulen bauen und erweitern. */
        SCHOOLS,
        /** Großlagen starten und beenden. */
        MAJOR,
        /** Verbandsevents starten und beenden. */
        EVENTS,
        /** Fremde Chatnachrichten und Beiträge im Forum löschen. */
        CHAT,
        /** Termine und Umfragen anlegen, Themen im Forum anheften und schließen. */
        BOARD,
        /** Sprechwünsche der anderen Mitglieder beantworten. */
        RADIO
    }

    /** Spalten für {@link #read}, die Tabelle heißt in der Abfrage {@code k}. */
    public static final String COLUMNS = "k.id AS rank_id, k.name AS rank_name, k.color AS rank_color, k.position AS rank_position, "
            + "k.kind AS rank_kind, k.rights AS rank_rights";

    public static Rank read(ResultSet rs) throws SQLException {
        Kind kind = Kind.valueOf(rs.getString("rank_kind"));
        List<Right> rights = kind == Kind.LEADER ? List.of(Right.values())
                : Arrays.stream((String[]) rs.getArray("rank_rights").getArray()).map(Right::valueOf).sorted().toList();
        return new Rank(rs.getLong("rank_id"), rs.getString("rank_name"), rs.getString("rank_color"), rs.getInt("rank_position"), kind, rights);
    }

    public boolean has(Right right) {
        return rights.contains(right);
    }

    public boolean leads() {
        return kind == Kind.LEADER;
    }

    /** Nur wer über dem anderen Rang steht, darf ihn vergeben oder seinen Inhaber entfernen. */
    public boolean above(Rank other) {
        return position < other.position;
    }
}
