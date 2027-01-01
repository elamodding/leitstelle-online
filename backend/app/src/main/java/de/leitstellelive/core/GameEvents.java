package de.leitstellelive.core;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ereignisse des internen Event-Busses (Spring {@code ApplicationEventPublisher}).
 *
 * <p>Neue Features hängen sich hier an, statt bestehenden Code zu ändern:
 * {@code @EventListener} läuft in derselben Transaktion, {@code @TransactionalEventListener} erst nach Commit.
 */
public final class GameEvents {

    private GameEvents() {
    }

    public record UserRegistered(long userId) {
    }

    /** @param rankPoints Punkte für den Rang nach dieser Buchung */
    public record CreditsChanged(long userId, long transactionId, long balance, long rankPoints, long amount, String reason) {
    }

    /** @param reward Prämien aller dabei erreichten Ränge */
    public record RankReached(long userId, long rankId, long reward) {
    }

    /** Persönliche Einstellungen ohne Einfluss auf den Spielablauf. */
    public record ProfileChanged(long userId) {
    }

    /** Spielgeschwindigkeit geändert. */
    public record SettingsChanged(long userId) {
    }

    public record BuildingChanged(long userId, long buildingId) {
    }

    public record AllianceBuildingChanged(long allianceId, long buildingId) {
    }

    /** Ein Spieler hat sein Gebäude abgerissen oder verloren. */
    public record BuildingRemoved(long userId, long buildingId) {
    }

    /** Grafikpacks oder die Gestaltung von Wachen haben sich geändert. @param userId {@code null} = bei vielen Spielern */
    public record DesignChanged(Long userId) {
    }

    /** Für diese Spieler klingt das Spiel jetzt anders. */
    public record SoundsChanged(Set<Long> userIds) {
    }

    /** Ein neues Gebäude ist fertig, noch in derselben Transaktion. */
    public record BuildingBuilt(long userId, long buildingId) {
    }

    /**
     * Mit einer fertigen Erweiterung fangen neue Leute an, noch in derselben Transaktion.
     *
     * @param trained so viele Leute der Wache haben danach mindestens diese Ausbildung
     */
    public record StaffArrived(long buildingId, int count, Map<String, Integer> trained) {
    }

    /** Wechsel zwischen Freiwilliger Feuerwehr und Berufsfeuerwehr, noch in derselben Transaktion. */
    public record StaffingChanged(long buildingId, boolean volunteer) {
    }

    /** Das beim Bau mitbestellte und schon bezahlte erste Fahrzeug kommt auf die Wache, in derselben Transaktion. */
    public record VehicleOrdered(long userId, long buildingId, String type) {
    }

    /** Ausrüstung, die zur allerersten Wache eines Spielers gehört und mit ihr bezahlt wird. */
    public record StartEquipmentOrdered(long userId, long buildingId, List<String> types) {
    }

    /** @param work fertige Stufe oder Erweiterung, {@code null} für das Gebäude selbst */
    public record ConstructionFinished(long userId, long buildingId, String building, String work) {
    }

    /** Freigegebene Lehrsäle oder offene Lehrgänge eines Verbunds haben sich geändert. */
    public record SchoolsChanged(long allianceId) {
    }

    /** In der Moderation gibt es etwas Neues zu prüfen. */
    public record ModerationWaiting(long newsId) {
    }

    /** Jemand hat sich für das Team beworben. */
    public record ApplicationReceived(long applicationId) {
    }

    /** Die eigene Bewerbung für das Team hat einen neuen Stand oder ist gelöscht. */
    public record ApplicationChanged(long userId) {
    }

    /** Das Spielkonto ist jetzt mit Discord verknüpft oder nicht mehr. */
    public record DiscordLinkChanged(long userId) {
    }

    /** Das Team fragt diesen Spieler noch einmal nach technischen Daten. */
    public record DeviceQuestionRequested(long userId) {
    }

    /** Eine globale Schule ist neu, geändert oder abgerissen, oder jemand hat sich an- oder abgemeldet. */
    public record GlobalSchoolChanged(long schoolId) {
    }

    /** @param userId Besitzer des Bereitstellungsraums, {@code null} beim globalen für alle */
    public record StagingChanged(Long userId, long areaId) {
    }

    /** Ab jetzt sammeln sich alle für eine geplante globale Lage. Kommt je Lage einmal, auch wenn der Raum schon lange offen ist. */
    public record StagingAnnounced(long areaId) {
    }

    /** Eine Liste, die der Client selbst lädt, hat sich geändert: {@code sites}, {@code market}, {@code bank}, {@code blueprints} oder {@code plans}. */
    public record OwnListChanged(long userId, String list) {
    }

    /** Auf der Lagetafel eines Einsatzes hat sich etwas getan. */
    public record MissionBoardChanged(long missionId) {
    }

    /** In einer Klinik ist jemand angekommen, entlassen oder verlegt worden. @param trips auch die Fahrten der Krankenwagen sind andere */
    public record ClinicChanged(long buildingId, long userId, Long allianceId, boolean trips) {
    }

    /** Notizen oder ignorierte Spieler haben sich geändert. */
    public record NotesChanged(long userId) {
    }

    /** Staus und Sperrungen sind entstanden oder vorbei. */
    public record TrafficChanged() {
    }

    /** Strecken oder laufende Streifenfahrten haben sich geändert. */
    public record PatrolsChanged(long userId) {
    }

    /** An den abgesetzten Abrollbehältern eines Spielers hat sich etwas geändert. */
    public record ContainersChanged(long userId) {
    }

    /**
     * @param followUp Name des Folgelehrgangs, der jetzt an derselben Schule beginnt
     * @param problem  Grund, warum Leute trotz gewünschtem Folgelehrgang heimfahren
     */
    public record CourseFinished(long userId, long courseId, String training, int participants, String followUp, String problem) {
    }

    /**
     * Eine Personalwerbung ist abgelaufen.
     *
     * @param joined  so viele Personen sind dazugekommen
     * @param noSpace so viele weitere fanden auf der Wache keinen Platz
     */
    public record CampaignFinished(long userId, long buildingId, String building, int joined, int noSpace) {
    }

    public record AaoChanged(long userId) {
    }

    /** Der Spieler hat eine freigegebene AAO-Vorlage angelegt, geändert oder zurückgezogen. */
    public record AaoShared(long userId) {
    }

    /** Status, Route oder Stammdaten eines Fahrzeugs haben sich geändert. */
    public record VehicleChanged(long userId, long vehicleId) {
    }

    /** Der Spieler hat ein Fahrzeug bezahlt, einzeln oder zusammen mit einem Neubau. */
    public record VehicleBought(long userId) {
    }

    /** Eine Bauarbeit des Spielers ist fertig, auch wenn die Bauzeit übersprungen wurde. */
    public record WorkDone(long userId) {
    }

    /**
     * Ein Abriss mit voller Erstattung macht Bauarbeiten und Käufe rückgängig.
     *
     * @param vehicles wann die Fahrzeuge bezahlt wurden
     */
    public record PurchaseRefunded(long userId, int works, List<Instant> vehicles) {
    }

    public record VehicleArrived(long userId, long vehicleId, long missionId) {
    }

    public record MissionCreated(long userId, long missionId) {
    }

    public record MissionUpdated(long userId, long missionId) {
    }

    /** {@code userId} hat den Einsatz für seinen Verbund freigegeben. */
    public record MissionShared(long userId, long missionId, long allianceId) {
    }

    /** Der Einsatz ist für den Verbund nicht mehr sichtbar, weil sein Besitzer ausgetreten ist. */
    public record MissionWithdrawn(long allianceId, long missionId) {
    }

    /**
     * Einsatz beendet. {@code success=false} bedeutet: ohne Bearbeitung abgelaufen oder abgebrochen.
     *
     * @param allianceId Verbund bei freigegebenen Einsätzen und Großlagen, sonst {@code null}
     * @param global     Großlage für alle Spieler
     * @param credits    Anteil je beteiligtem Spieler, vor Abzug der Verbundsabgabe
     */
    public record MissionFinished(long userId, Long allianceId, boolean global, long missionId, boolean success,
                                  Map<Long, Long> credits) {
    }

    /** Stammdaten, Mitglieder oder Bewerbungen eines Verbunds haben sich geändert. */
    public record AllianceChanged(long allianceId) {
    }

    public record TreasuryChanged(long allianceId) {
    }

    /** Projekte, Zuschüsse, Startpaket oder Wochenziel eines Verbunds haben sich geändert. */
    public record AllianceFundsChanged(long allianceId) {
    }

    /** Ein Verbandsprojekt wirkt jetzt anders. {@code kind} heißt wie die Art der Booster. */
    public record AllianceProjectRaised(long allianceId, String kind) {
    }

    /** Der Spieler ist einem Verbund beigetreten oder gehört keinem mehr an. */
    public record MembershipChanged(long userId) {
    }

    /** Eigene Bewerbungen oder Einladungen des Spielers haben sich geändert. */
    public record AllianceRequestsChanged(long userId) {
    }

    /**
     * Mitglieder sind gerade ausgeschieden, noch in derselben Transaktion.
     *
     * @param dissolved der ganze Verbund wird aufgelöst
     */
    public record AllianceMembersRemoved(long allianceId, Set<Long> userIds, boolean dissolved) {
    }

    /** Neue oder gelöschte Chatnachricht. */
    public record ChatMessageChanged(long messageId) {
    }

    /** Einzelruf einer Besatzung: neu, beantwortet oder beendet. */
    public record CrewCallChanged(long userId, long callId) {
    }

    /** Ein Stream Deck ist verbunden oder getrennt. */
    public record DeckChanged(long userId) {
    }

    /** Eine Taste am Stream Deck. @param tab Fenster, das sie ausführt */
    public record DeckCommand(long userId, String tab, String action, String value) {
    }

    public record RadioMessageCreated(long userId, long messageId) {
    }

    public record MaintenanceChanged(boolean enabled) {
    }

    /** Das Team hat mehr geändert, als einzelne Nachrichten abbilden. Der Client lädt den ganzen Zustand neu. */
    public record StateReset(long userId) {
    }

    /** Hinweis des Teams, der sofort als Banner erscheint. */
    public record NoticeSent(long userId, String text) {
    }

    /** Neue, gelesene oder gelöschte Nachricht im Postfach. */
    public record InboxChanged(long userId) {
    }

    /** Einsatz-, Fahrzeug-, Gebäude- oder Lehrgangstypen haben sich geändert. */
    public record CatalogChanged() {
    }

    /** Einstellungen, Events, Ankündigungen oder Neuigkeiten haben sich geändert, begonnen oder sind abgelaufen. */
    public record WorldChanged() {
    }

    /** Fortschritt oder abgeholte Belohnung eines Spielers bei einem Event. */
    public record EventProgressChanged(long userId) {
    }

    /** Belohnungen, Bestand oder laufende Booster des Spielers haben sich geändert. */
    public record RewardsChanged(long userId) {
    }

    /** Termine, Umfragen oder Forum eines Verbunds. */
    public record BoardChanged(long allianceId) {
    }

    /** @param names neu verliehene Auszeichnungen */
    public record MedalsEarned(long userId, java.util.List<String> names, long credits) {
    }

    /** Fortschritt, Abholung oder neue Missionen. */
    public record QuestsChanged(long userId) {
    }

    /** Freundesliste oder Anfragen haben sich geändert. {@code request}: Name, wenn eine Anfrage dazukam. */
    public record FriendsChanged(long userId, String request) {
    }

    /** Zwei Spieler sind keine Freunde mehr. */
    public record FriendshipEnded(Set<Long> userIds) {
    }

    /** Neue Nachricht oder neuer Stand in einem Ticket, an dem der Spieler teilnimmt. */
    public record TicketChanged(long userId, long ticketId) {
    }

    /**
     * Der Einsatz wurde vom Team gelöscht.
     *
     * @param userIds wer ihn gesehen hat, {@code null} für alle Spieler
     */
    public record MissionDeleted(Set<Long> userIds, long missionId) {
    }

    /** Im öffentlichen Forum gibt es etwas, das nach Discord muss. */
    public record ForumChanged() {
    }
}
