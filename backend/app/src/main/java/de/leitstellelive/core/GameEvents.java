package de.leitstellelive.core;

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

    public record CreditsChanged(long userId, long transactionId, long balance, long amount, String reason) {
    }

    /** Persönliche Einstellungen ohne Einfluss auf den Spielablauf. */
    public record ProfileChanged(long userId) {
    }

    /** Spielgeschwindigkeit geändert. */
    public record SettingsChanged(long userId) {
    }

    public record BuildingChanged(long userId, long buildingId) {
    }

    /** Neues Gebäude, noch in derselben Transaktion. */
    public record BuildingBuilt(long userId, long buildingId) {
    }

    public record CourseFinished(long userId, long courseId, String training, int participants) {
    }

    public record AaoChanged(long userId) {
    }

    /** Status, Route oder Stammdaten eines Fahrzeugs haben sich geändert. */
    public record VehicleChanged(long userId, long vehicleId) {
    }

    public record VehicleArrived(long userId, long vehicleId, long missionId) {
    }

    public record MissionCreated(long userId, long missionId) {
    }

    public record MissionUpdated(long userId, long missionId) {
    }

    /** Einsatz beendet. {@code success=false} bedeutet: ohne Bearbeitung abgelaufen. */
    public record MissionFinished(long userId, long missionId, boolean success, long credits) {
    }

    public record RadioMessageCreated(long userId, long messageId) {
    }

    public record MaintenanceChanged(boolean enabled) {
    }
}
