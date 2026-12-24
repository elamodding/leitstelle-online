package de.leitstellelive.missions;

import java.time.Instant;

/**
 * Für wen eine Großlage da ist: für einen Verbund oder für alle Spieler.
 *
 * @param allianceId {@code null} bei einer globalen Lage
 * @param scale      Umfang gegenüber der Vorlage, bei Verbünden immer 1
 * @param expiresAt  festes Ende einer globalen Lage, sonst {@code null}
 */
record MajorScope(Long allianceId, int scale, Instant expiresAt) {

    static MajorScope of(long allianceId) {
        return new MajorScope(allianceId, 1, null);
    }

    static MajorScope global(int scale, Instant expiresAt) {
        return new MajorScope(null, scale, expiresAt);
    }

    /** @return {@code null} bei gewöhnlichen Einsätzen */
    static MajorScope of(MissionRepository.Mission mission) {
        return mission.major() ? new MajorScope(mission.allianceId(), mission.scale(), mission.expiresAt()) : null;
    }

    boolean global() {
        return allianceId == null;
    }
}
