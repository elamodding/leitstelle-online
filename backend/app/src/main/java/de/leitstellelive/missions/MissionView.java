package de.leitstellelive.missions;

import de.leitstellelive.content.Extra;
import de.leitstellelive.speech.Speaker;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Einsatz, wie ihn der Client sieht.
 *
 * @param requirements    Stand mit den Fahrzeugen vor Ort
 * @param withEnroute     Stand, sobald auch alle anfahrenden und weiteralarmierten Fahrzeuge da sind (gleiche Reihenfolge)
 * @param helpfulTypes    je Anforderung die Fahrzeugtypen, die etwas dazu beitragen (gleiche Reihenfolge)
 * @param helpfulEquipment wie {@code helpfulTypes}, für verladene Ausrüstung
 * @param persons         Patienten und Gefangene, auch bereits abtransportierte
 * @param reports         Verlauf, neueste zuerst
 * @param ownerId         Besitzer, bei Großlagen wer sie gestartet hat
 * @param allianceId      Verbund, für den der Einsatz freigegeben ist, sonst {@code null}
 * @param major           Großlage des Verbunds
 * @param global          Großlage für alle Spieler, {@code ownerId} ist dann 0 und {@code ownerName} leer
 * @param expiresAt       festes Ende einer globalen Lage, sonst {@code null}
 * @param helpers         Namen der Beteiligten einer globalen Lage nach ihrer Nummer, sonst leer
 * @param special         vom Team erzeugt: ADMIN, EVENT oder TEST, sonst {@code null}
 * @param workSpeed       Tempo der laufenden Abarbeitung. Mehr Pumpenleistung als nötig macht das Abpumpen schneller
 * @param vehicleIds      zugeordnete Fahrzeuge aller Beteiligten
 * @param queued          weiteralarmierte Fahrzeuge aller Beteiligten. Sie kommen nach ihrem jetzigen Einsatz
 * @param personnelOnSite Einsatzkräfte vor Ort je Organisation
 * @param call            Notruf, solange die Lage nicht vor Ort geprüft ist. Alle anderen Werte folgen dann der
 *                        Einstufung des Spielers, vor ihr ist {@code org} „call“ und die Adresse leer
 * @param protocol        Einsatzprotokoll aus der Notrufabfrage, sonst leer
 * @param containers      abgesetzte Abrollbehälter aller Beteiligten
 * @param aidUntil        ab dann ist die Amtshilfe der Bundeswehr genehmigt, {@code null} ohne Antrag
 * @param phases          Abschnitte vor der eigentlichen Arbeit, meist leer
 * @param guard           Absicherung, die ihre Fahrzeuge nach der Uhr bindet
 * @param flight          Weg des flüchtenden Wagens, solange er fährt, sonst {@code null}
 * @param fireWatch       ob danach eine Brandwache bleibt, {@code null}, wenn es hier keine gibt
 * @param extras          Hilfe, die zusätzliche Credits bringt
 * @param dispatcher      Disponent, der ihn übernommen hat, sonst {@code null}. Dann gibt es weniger Credits
 */
public record MissionView(long id, long version, String org, String keyword, String previousKeyword,
                          String description, String address, double lat, double lon, long credits,
                          int durationSeconds, long workRemainingMs, Instant workEndsAt, double workSpeed, Instant createdAt,
                          int vehiclesEnroute, int vehiclesOnSite, Map<String, Integer> personnelOnSite,
                          List<RequirementRule.Status> requirements, List<RequirementRule.Status> withEnroute,
                          List<List<Long>> helpfulTypes, List<List<Long>> helpfulEquipment,
                          List<PersonRepository.Person> persons,
                          List<MissionRepository.Report> reports, long ownerId, String ownerName, Long allianceId,
                          boolean major, boolean global, Instant expiresAt, Map<Long, String> helpers, String special, List<Long> vehicleIds, List<Queued> queued, CallView call,
                          Map<EmergencyCalls.Field, String> protocol, String dispatcher, List<Container> containers,
                          Instant aidUntil, List<Phase> phases, List<Help> extras, boolean guard, Flight flight, FireWatch.Choice fireWatch) {

    /** Eine globale Lage gehört allen. Wer vom Team sie gestartet hat, geht die Spieler nichts an. */
    MissionView anonymous() {
        return new MissionView(id, version, org, keyword, previousKeyword, description, address, lat, lon, credits,
                durationSeconds, workRemainingMs, workEndsAt, workSpeed, createdAt, vehiclesEnroute, vehiclesOnSite,
                personnelOnSite, requirements, withEnroute, helpfulTypes, helpfulEquipment, persons, reports, 0, "",
                allianceId, major, global, expiresAt, helpers, special, vehicleIds, queued, call, protocol, dispatcher, containers, aidUntil, phases, extras, guard, flight, fireWatch);
    }

    /** Willkommene Zusatzhilfe. @param there schon vor Ort @param enroute unterwegs @param types Fahrzeugtypen, die dafür in Frage kommen */
    public record Help(Extra kind, String label, boolean there, boolean enroute, List<Long> types) {
    }

    public record Container(long id, long userId, long typeId) {
    }

    public record Queued(long id, long userId, long typeId, String callsign) {
    }

    /**
     * @param answered vorher klingelt es nur, {@code opening} ist dann leer
     * @param options  Stichworte zur Auswahl, nach der Einstufung leer
     * @param speaker  wer am Apparat ist, damit die Stimme passt, vor dem Abheben {@code null}
     */
    public record CallView(EmergencyCalls.CallState state, boolean answered, String opening, List<Answer> answers,
                           List<Choice> options, Speaker speaker) {
    }

    /** @param topics worüber die Antwort Auskunft gibt @param said eigene Worte des Spielers statt einer vorgegebenen Frage */
    public record Answer(List<EmergencyCalls.Question> topics, String said, String text) {
    }

    public record Choice(String key, String keyword, String org) {
    }
}
