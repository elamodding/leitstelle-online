package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.Procedure;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/**
 * Nicht immer stimmt die Meldung: Manches ist ein Fehlalarm oder halb so wild, manches schlimmer als gedacht. Das wird beim
 * Entstehen ausgewürfelt und zeigt sich, wenn das erste Fahrzeug eintrifft.
 */
@Component
class Surprises {

    /** {@code WORSENED}: Das erste Fahrzeug hat es gemeldet, gleich wird umgewandelt. */
    enum Surprise { FALSE, MILD, WORSE, WORSENED }

    private static final int FALSE_ALARM_SECONDS = 60;
    private static final List<String> NOTHING = List.of(
            "Vor Ort ist nichts festzustellen. Die Meldung kam in guter Absicht, eine kurze Kontrolle genügt.",
            "Der Anrufer hat sich geirrt. Es ist alles in Ordnung, ihr seht euch noch einmal um und rückt dann ein.",
            "Alles halb so wild: Hier braucht niemand Hilfe. Nach einer Kontrolle ist der Einsatz beendet.");

    private final MissionRepository missions;
    private final PersonCare care;
    private final GameSettings settings;
    private final JobService jobs;

    Surprises(MissionRepository missions, PersonCare care, GameSettings settings, JobService jobs) {
        this.missions = missions;
        this.care = care;
        this.settings = settings;
        this.jobs = jobs;
    }

    /** Nur für zufällig entstandene Einsätze. Schlimmer kommt es nur, wo die Vorlage eine Eskalation kennt. */
    void roll(long missionId, MissionTemplate template) {
        if (!settings.getBoolean("feature.surprises") || template.procedure() == Procedure.GUARD || template.procedure() == Procedure.CHASE) {
            return;
        }
        double ticket = ThreadLocalRandom.current().nextDouble();
        double wrong = settings.getDouble("surprises.falseShare");
        double mild = wrong + settings.getDouble("surprises.mildShare");
        double worse = mild + settings.getDouble("surprises.worseShare");
        Surprise surprise = ticket < wrong ? Surprise.FALSE : ticket < mild ? Surprise.MILD
                : ticket < worse && !template.escalations().isEmpty() ? Surprise.WORSE : null;
        if (surprise == null) {
            return;
        }
        missions.setSurprise(missionId, surprise.name());
        if (surprise == Surprise.WORSE) {
            missions.setEscalation(missionId, template.escalations().get(ThreadLocalRandom.current().nextInt(template.escalations().size())).template());
        }
    }

    /** Das erste Fahrzeug ist da. Der Einsatz muss gesperrt sein. */
    void reveal(Mission mission, Instant now) {
        if (mission.surprise() == null) {
            return;
        }
        long id = mission.id();
        switch (Surprise.valueOf(mission.surprise())) {
            case FALSE -> {
                care.dismissAll(id);
                missions.setExtras(id, List.of());
                missions.ease(id, "Fehlalarm", NOTHING.get(ThreadLocalRandom.current().nextInt(NOTHING.size())), "[]",
                        settings.getDouble("surprises.falseCredits"), Math.min(FALSE_ALARM_SECONDS, mission.durationSeconds()));
                missions.addReport(id, null, "Fehlalarm: Statt „" + mission.keyword() + "“ ist hier nichts zu tun.", now);
            }
            case MILD -> {
                missions.ease(id, mission.keyword(), mission.description(), mission.requirements().toString(),
                        settings.getDouble("surprises.mildCredits"), Math.max(30, mission.durationSeconds() / 2));
                missions.addReport(id, null, "Die Lage ist harmloser als gemeldet und schneller erledigt.", now);
            }
            case WORSE -> {
                missions.setSurprise(id, Surprise.WORSENED.name());
                jobs.schedule(MissionDevelopment.ESCALATE_JOB, id, now);
            }
            case WORSENED -> {
            }
        }
    }
}
