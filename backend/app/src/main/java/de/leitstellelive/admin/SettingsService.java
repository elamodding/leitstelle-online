package de.leitstellelive.admin;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.CatalogChanged;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.help.KnowledgeSource;
import de.leitstellelive.help.Piece;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Spieleinstellungen, die sich im Admin-Bereich ändern lassen, mit ihren erlaubten Werten. */
@Service
class SettingsService implements KnowledgeSource {

    /** Gruppen, die nur das Team etwas angehen. */
    private static final Set<String> INTERNAL = Set.of("E-Mail", "Newsletter", "Funksprüche durch die KI", "Fehlalarme", "Kartengrenzen", "Updates");

    enum Page { ECONOMY, SYSTEM }

    /** FACTOR zeigt die Oberfläche als Prozentwert, CHOICE als Auswahlliste. */
    enum Kind { INTEGER, DECIMAL, FACTOR, BOOLEAN, CHOICE }

    /** @param options Texte der Auswahl, ihre Nummer ist der Wert */
    record Definition(Page page, String group, String key, String label, Kind kind, double min, double max, List<String> options) {
        Definition(Page page, String group, String key, String label, Kind kind, double min, double max) {
            this(page, group, key, label, kind, min, max, List.of());
        }
    }

    /** @param standard Vorgabe des Spiels */
    record Setting(String group, String key, String label, Kind kind, double min, double max, JsonNode value,
                   JsonNode standard, List<String> options) {
    }

    static final List<Definition> DEFINITIONS = List.of(
            factor("Einnahmen", "economy.missionCreditsFactor", "Vergütung für Einsätze und Transporte", 0.1, 10),
            number("Einnahmen", "economy.patientCredits", "Credits je Patient", 100_000),
            number("Einnahmen", "economy.prisonerCredits", "Credits je Gefangenem", 100_000),
            factor("Einnahmen", "economy.wrongDepartmentFactor", "Anteil bei falscher Fachabteilung", 0, 1),
            factor("Kosten", "economy.buildingCostFactor", "Preise für Gebäude und Erweiterungen", 0, 10),
            factor("Kosten", "economy.vehicleCostFactor", "Preise für Fahrzeuge", 0, 10),
            factor("Bauen", "construction.timeFactor", "Bauzeiten, 0 = sofort fertig", 0, 10),
            new Definition(Page.ECONOMY, "Bauen", "construction.maxHours", "Längste Bauzeit in Stunden", Kind.INTEGER, 1,
                    720),
            number("Bauen", "construction.skipPerMinute", "Bauzeit überspringen: Credits je restlicher Minute", 1_000_000),
            number("Bauen", "demolition.refundHours", "Abriss mit voller Erstattung in den ersten Stunden", 720),
            number("Bauen", "demolition.extensionPercent", "Rückbau einer Erweiterung: Prozent des Baupreises zurück", 100),
            number("Bauen", "demolition.feePercent", "Abriss danach: Prozent des Baupreises je Ausbau", 100),
            number("Kosten", "economy.resalePercent", "Verkauf von Fahrzeugen und Ausrüstung: Prozent des bezahlten Preises", 100),
            number("Kosten", "refit.costTank", "Umrüsten im FTZ: Löschwassertank, Prozent des Fahrzeugpreises für die ersten 10 % mehr. Danach steigt der Preis mit jedem weiteren Prozent", 1000),
            number("Kosten", "refit.costPump", "Umrüsten im FTZ: Pumpenleistung, Prozent des Fahrzeugpreises für die ersten 10 % mehr. Danach steigt der Preis mit jedem weiteren Prozent", 1000),
            number("Kosten", "refit.costLoad", "Umrüsten im FTZ: Ladefläche, Prozent des Fahrzeugpreises für die ersten 10 % mehr. Danach steigt der Preis mit jedem weiteren Prozent", 1000),
            number("Kosten", "refit.costSpeed", "Umrüsten im FTZ: Tempo, Prozent des Fahrzeugpreises für die ersten 10 % mehr. Danach steigt der Preis mit jedem weiteren Prozent", 1000),
            number("Bauen", "relocation.freeHours", "Gebäude kostenlos verschieben in den ersten Stunden", 720),
            number("Bauen", "relocation.feePercent", "Verschieben danach: Prozent des Baupreises", 100),
            number("Bauen", "relocation.waitHours", "Verschieben danach: höchstens alle so viele Stunden", 720),
            number("Kosten", "staff.salary", "Gehalt je Hauptamtlichem und Disponenten, jedes Mal in Credits. Ehrenamtliche kosten nichts", 100_000),
            number("Kosten", "staff.moveFee", "Personal verlegen: Bearbeitungsgebühr je Person", 100_000),
            new Definition(Page.ECONOMY, "Kosten", "staff.salaryHours", "Gehalt wird alle so viele Stunden bezahlt, auch wenn der Spieler nicht im Spiel ist", Kind.INTEGER, 1, 168),
            number("Kosten", "economy.doctorCost", "Notarzt vom Krankenhaus, Credits je Abholung", 100_000),
            new Definition(Page.SYSTEM, "Transport", "transport.doctorSeconds", "Halt am Krankenhaus zum Abholen des Notarztes in Sekunden",
                    Kind.INTEGER, 0, 600),
            new Definition(Page.SYSTEM, "Transport", "transport.detainedShare", "Bei Polizeieinsätzen ist so viel Prozent der Patienten festgenommen, eine Streife fährt mit ins Krankenhaus", Kind.INTEGER, 0, 100),
            new Definition(Page.SYSTEM, "Transport", "transport.escort", "Notarzt begleitet schwer Verletzte ins Krankenhaus", Kind.BOOLEAN, 0, 1),
            new Definition(Page.SYSTEM, "Transport", "transport.rendezvous", "Notarzt-Rendezvous: RTW und Notarzt dürfen sich auf dem Weg in die Klinik treffen", Kind.BOOLEAN, 0, 1),
            new Definition(Page.SYSTEM, "Transport", "transport.rendezvousMinutes", "Rendezvous: nur, wenn der Notarzt noch mindestens so viele Minuten braucht", Kind.INTEGER, 1, 120),
            new Definition(Page.SYSTEM, "Transport", "transport.rendezvousSeconds", "Rendezvous: So lange dauert das Umsteigen in Sekunden", Kind.INTEGER, 0, 600),
            new Definition(Page.SYSTEM, "Transport", "transport.handoverSeconds", "Übergabe am Transportziel in Sekunden", Kind.INTEGER, 1, 3600),
            new Definition(Page.SYSTEM, "Transport", "transport.bedMinutes", "So viele Minuten bleibt ein Bett belegt", Kind.INTEGER, 1, 10_000),
            number("Einnahmen", "patients.onSiteCredits", "Credits je Patient, der vor Ort versorgt wird", 100_000),
            number("Kosten", "patients.teleDoctorCost", "Telenotarzt, Credits je Zuschaltung", 100_000),
            new Definition(Page.SYSTEM, "Patienten", "patients.worsenMinutes",
                    "Minuten bis zur Verschlechterung bei Rot. Bei Gelb doppelt, bei Grün dreimal so lang", Kind.INTEGER, 1, 1440),
            new Definition(Page.SYSTEM, "Patienten", "patients.farMinutes",
                    "Ab dieser Fahrzeit in Minuten gilt das Krankenhaus bei Rot als zu weit entfernt", Kind.INTEGER, 1, 1440),
            new Definition(Page.SYSTEM, "Patienten", "patients.childShare",
                    "So viel Prozent der weiteren Verletzten bei Unfällen und Bränden sind Kinder. Einsätze für die Kinderklinik haben immer Kinder", Kind.INTEGER, 0, 100),
            new Definition(Page.SYSTEM, "Behandlungsplatz", "treatment.setupMinutes", "Aufbau in Minuten", Kind.INTEGER, 0, 240),
            new Definition(Page.SYSTEM, "Behandlungsplatz", "treatment.minPatients",
                    "Außer bei Großschadenslagen erst ab so vielen Patienten erlaubt", Kind.INTEGER, 1, 100),
            new Definition(Page.SYSTEM, "Behandlungsplatz", "treatment.bedMinutes", "So viele Minuten belegt ein übergebener Patient einen Platz", Kind.INTEGER, 1, 1440),
            number("Einnahmen", "treatment.clearCredits", "Krankentransport vom aufgelösten Behandlungsplatz: Grundbetrag des Einsatzes", 100_000),
            number("Einnahmen", "treatment.creditsPercent", "Behandlungsplatz an der Einsatzstelle: Prozent der Vergütung eines Patiententransports", 500),
            new Definition(Page.SYSTEM, "Transport", "transport.cellMinutes", "So viele Minuten bleibt eine Zelle belegt", Kind.INTEGER, 1, 10_000),
            new Definition(Page.ECONOMY, "Personalwerbung", "campaigns.stepHours",
                    "Laufzeitschritt in Stunden. Spieler wählen einen, zwei oder drei", Kind.INTEGER, 1, 24),
            number("Personalwerbung", "campaigns.costPerDay", "Credits je Laufzeitschritt und Stärke", 1_000_000),
            number("Personalwerbung", "campaigns.planCostPerDay", "Geplante Aktion für Ehrenamtliche: Credits je Laufzeitschritt und Stärke", 1_000_000),
            factor("Personalwerbung", "campaigns.membersPerDay", "Neue Personen je Laufzeitschritt und Stärke", 0.1, 20),
            number("Personalwerbung", "campaigns.aiPerDay", "Bewertungen durch die KI in 24 Stunden", 100_000),
            new Definition(Page.ECONOMY, "Personalwerbung", "campaigns.questions",
                    "Rückfragen, wenn eine Aktion zu knapp beschrieben ist", Kind.BOOLEAN, 0, 1),
            number("Kosten", "economy.airHornCost", "Presslufthorn für ein THW-Fahrzeug, Credits Aufpreis", 1_000_000),
            number("Belohnungen und Booster", "daily.credits", "Tägliche Belohnung: Credits am ersten Tag", 100_000_000),
            number("Belohnungen und Booster", "daily.step", "Tägliche Belohnung: so viele Credits mehr mit jedem Tag in Folge", 10_000_000),
            factor("Belohnungen und Booster", "booster.factor", "Zufälliger Booster am siebten Tag: Stärke", 1.1, 10),
            new Definition(Page.ECONOMY, "Belohnungen und Booster", "booster.minutes", "Zufälliger Booster am siebten Tag: Dauer in Minuten",
                    Kind.INTEGER, 1, 10_080),
            factor("Belohnungen und Booster", "booster.allianceShare", "Zufälliger Booster am siebten Tag: Anteil für den ganzen Verbund", 0, 1),
            number("Leitstellengebäude", "dispatch.hireCost", "Einstellen und Ausbilden, Credits je Disponent", 10_000_000),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.maxPerCenter", "Disponenten je Leitstelle ohne Erweiterungen", Kind.INTEGER, 1, 50),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.trainingMinutes",
                    "Ausbildung je Disponent in Minuten, dazu gilt die Dauer von Lehrgängen", Kind.INTEGER, 0, 10_080),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.perDay", "Einsätze je Disponent und Tag", Kind.INTEGER, 1, 200),
            factor("Leitstellengebäude", "dispatch.creditsFactor", "Anteil der Credits bei automatisch disponierten Einsätzen", 0, 1),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.offlineMinutes",
                    "Sie beginnen so viele Minuten, nachdem der Spieler gegangen ist", Kind.INTEGER, 2, 1440),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.intervalMinutes",
                    "Minuten zwischen zwei Einsätzen, die sie übernehmen", Kind.INTEGER, 0, 1440),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.maxDays",
                    "Sie hören auf, wenn der Spieler so viele Tage nicht da war", Kind.INTEGER, 1, 365),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.level2", "Stufe 2: ab so vielen übernommenen Einsätzen", Kind.INTEGER, 0, 100_000),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.level3", "Stufe 3: ab so vielen übernommenen Einsätzen", Kind.INTEGER, 0, 100_000),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.level4", "Stufe 4: ab so vielen übernommenen Einsätzen", Kind.INTEGER, 0, 100_000),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.level5", "Stufe 5: ab so vielen übernommenen Einsätzen", Kind.INTEGER, 0, 100_000),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.levelMissions", "Mehr Einsätze am Tag je Stufe", Kind.INTEGER, 0, 50),
            factor("Leitstellengebäude", "dispatch.levelCredits", "Mehr Anteil der Credits je Stufe (0,02 = 2 Prozentpunkte)", 0, 1),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.leadMissions", "Schichtleiter: mehr Einsätze am Tag für jeden in der Leitstelle", Kind.INTEGER, 0, 50),
            number("Leitstellengebäude", "dispatch.focusCost", "Fachlehrgang, Credits je Disponent", 10_000_000),
            new Definition(Page.ECONOMY, "Leitstellengebäude", "dispatch.focusMinutes", "Fachlehrgang in Minuten, dazu gilt die Dauer von Lehrgängen", Kind.INTEGER, 0, 10_080),
            factor("Leitstellengebäude", "dispatch.focusCredits", "Mehr Anteil der Credits bei Einsätzen aus dem Fachgebiet", 0, 1),
            number("Kosten", "alliance.foundingCost", "Credits für die Gründung eines Verbunds", 100_000_000),
            factor("Ausbildung", "trainings.durationFactor", "Dauer von Lehrgängen, höchstens werden es 12 Stunden", 0.01, 10),
            new Definition(Page.ECONOMY, "Ausbildung", "trainings.sharing", "Spieler dürfen Lehrsäle eigener Schulen für ihren Verbund freigeben",
                    Kind.BOOLEAN, 0, 1),
            number("Ausbildung", "trainings.maxFee", "Höchste Gebühr je Teilnehmer aus dem Verbund", 1_000_000),
            new Definition(Page.ECONOMY, "Ausbildung", "trainings.maxWaitHours", "So viele Stunden warten Schulen höchstens auf weitere Teilnehmer, 0 = nie",
                    Kind.INTEGER, 0, 24),
            new Definition(Page.ECONOMY, "Einsätze", "missions.intervalSeconds",
                    "Mittlerer Abstand neuer Einsätze je Spieler in Sekunden", Kind.INTEGER, 10, 3600),
            new Definition(Page.ECONOMY, "Einsätze", "missions.perStation",
                    "Gleichzeitige Einsätze je Wache: Grundwert", Kind.INTEGER, 1, 50),
            new Definition(Page.ECONOMY, "Einsätze", "missions.vehiclesPerExtra",
                    "Ein Einsatz mehr je so viele Fahrzeuge auf der Wache, 0 = nie", Kind.INTEGER, 0, 100),
            new Definition(Page.ECONOMY, "Einsätze", "missions.followUps",
                    "Folgeeinsätze, für die ein Fahrzeug zugleich vorgemerkt sein kann", Kind.INTEGER, 1, 20),
            new Definition(Page.ECONOMY, "Einsätze", "missions.pumpMaxFactor",
                    "Abpumpen mit mehr Pumpenleistung: höchstens so viel schneller", Kind.FACTOR, 1, 20),
            new Definition(Page.ECONOMY, "Einsätze", "missions.leaderBonus", "Zuschlag, wenn ein Zugführer vom Einsatzleitwagen aus führt", Kind.FACTOR, 0, 2),
            new Definition(Page.ECONOMY, "Einsätze", "missions.leaderVehicles", "Dafür müssen mindestens so viele Fahrzeuge am Einsatzort sein, der Einsatzleitwagen zählt mit",
                    Kind.INTEGER, 1, 50),
            factor("Einzelruf", "crewCalls.share", "Wahrscheinlichkeit je eintreffendem Fahrzeug, wenn vor Ort noch etwas fehlt", 0, 1),
            new Definition(Page.ECONOMY, "Einzelruf", "crewCalls.pauseMinutes", "Mindestabstand zweier Anrufe je Spieler in Minuten",
                    Kind.INTEGER, 0, 1440),
            new Definition(Page.ECONOMY, "Einzelruf", "crewCalls.maxTurns", "Höchstens so viele Antworten je Gespräch", Kind.INTEGER, 1, 20),
            number("Einzelruf", "crewCalls.bonus", "Credits für eine richtige Auskunft", 1_000_000),
            factor("Leitstellengebäude", "radio.controlShare", "Anteil der Lagemeldungen, die das Leitstellengebäude annimmt", 0, 1),
            new Definition(Page.ECONOMY, "Notrufabfrage", "calls.share",
                    "Anteil der Einsätze, die als Notruf eingehen", Kind.FACTOR, 0, 1),
            new Definition(Page.ECONOMY, "Notrufabfrage", "calls.bonus",
                    "Zuschlag für die richtige Einstufung", Kind.FACTOR, 0, 2),
            new Definition(Page.ECONOMY, "Notrufabfrage", "calls.maxTurns",
                    "Eigene Fragen je Notruf", Kind.INTEGER, 1, 50),
            new Definition(Page.ECONOMY, "Notrufabfrage", "calls.ai",
                    "KI spielt Anrufer und Besatzungen am Telefon, wenn sie eingerichtet ist", Kind.BOOLEAN, 0, 1),
            new Definition(Page.ECONOMY, "Notrufabfrage", "calls.aiPerDay",
                    "Antworten der KI in 24 Stunden, danach gelten die festen Antworten", Kind.INTEGER, 0, 100_000),

            system("Funksprüche durch die KI", "radio.ai", "KI schreibt ab und zu neue Funksprüche", Kind.BOOLEAN, 0, 1),
            system("Funksprüche durch die KI", "radio.aiHours", "Neue Funksprüche alle so viele Stunden, solange gespielt wird", Kind.INTEGER, 1, 168),
            system("Funksprüche durch die KI", "radio.aiShare", "Anteil am Funk in Prozent, der Rest sind die festen Texte", Kind.INTEGER, 0, 100),
            system("Funksprüche durch die KI", "radio.aiKeep", "So viele Funksprüche bleiben je Anlass", Kind.INTEGER, 5, 200),
            system("Start", "system.registrationOpen", "Registrierung offen", Kind.BOOLEAN, 0, 1),
            system("Updates", "updates.nightly", "Fertige Updates nachts von selbst installieren", Kind.BOOLEAN, 0, 1),
            system("Updates", "updates.hour", "Ab so viel Uhr deutscher Zeit", Kind.INTEGER, 0, 23),
            system("Updates", "updates.finishMissions", "Nach jedem Update einmal alle offenen Einsätze beenden, außer Großlagen und globalen Lagen, bezahlt wird nur die geleistete Arbeit", Kind.BOOLEAN, 0, 1),
            system("Updates", "updates.enrouteShare", "Mindestvergütung in Prozent beim Beenden nach einem Update, sobald ein Fahrzeug alarmiert ist, 0 = keine", Kind.INTEGER, 0, 100),
            system("Updates", "updates.noticeMinutes", "Hinweis an die Spieler vor einem geplanten Update in Minuten, 0 = keiner", Kind.INTEGER, 0, 1440),
            system("Start", "economy.startCredits", "Startkapital neuer Spieler", Kind.INTEGER, 0, 1_000_000_000),
            system("Start", "economy.discordLinkCredits", "Einmalige Credits für das Verknüpfen mit Discord, 0 = keine", Kind.INTEGER, 0, 1_000_000_000),
            system("Start", "economy.emailCredits", "Credits für die bestätigte E-Mail-Adresse nach dem Registrieren mit Discord, 0 = keine", Kind.INTEGER, 0, 1_000_000_000),
            system("Start", "economy.newsletterCredits", "Einmalige Credits für das Abonnieren des Newsletters, 0 = keine", Kind.INTEGER, 0, 1_000_000_000),
            system("Start", "newsletter.keepHours", "Wer den Newsletter in so vielen Stunden wieder abbestellt, gibt diese Credits zurück, 0 = nie", Kind.INTEGER, 0, 8760),
            system("Start", "discord.reminderDays", "Alle so viele Tage erinnert ein Fenster an das Verknüpfen mit Discord, 0 = nie", Kind.INTEGER, 0, 365),
            system("Start", "social.sessionMinutes", "Social-Media-Accounts: so viele Minuten läuft eine temporäre Sitzung mit einem anderen Account höchstens", Kind.INTEGER, 10, 1440),
            system("Start", "creator.asks", "So oft fragt das Spiel Spieler, die sich vor den Creator-Codes registriert haben, nach einem Code, 0 = nie", Kind.INTEGER, 0, 20),
            system("Start", "game.freeStations", "Kostenlose erste Wachen", Kind.INTEGER, 0, 10),
            system("Einsatztempo", "game.maxSpeed", "Häufigkeit neuer Einsätze: höchste Stufe für Spieler, 1 = normal", Kind.DECIMAL, 1, 10),
            system("Einsatztempo", "missions.workFactor", "Arbeitstempo am Einsatzort für alle, gilt ab dem nächsten Arbeitsbeginn", Kind.FACTOR, 0.25, 10),
            system("Einsatztempo", "missions.breathingSpeed", "Atemschutz-Nachschub vor Ort (GW-A, AB-Atemschutz, RC Atemschutz): so viel schneller geht die Arbeit", Kind.FACTOR, 0, 2),
            system("Einsatztempo", "routing.speedFactor", "Fahrtempo aller Fahrzeuge, gilt für neue Fahrten", Kind.FACTOR, 0.25, 10),
            system("Einsatztempo", "routing.emergencyFactor", "Fahrtempo mit Sonderrechten im Vergleich zur normalen Fahrt", Kind.FACTOR, 1, 3),
            system("Einsatztempo", "speed.departGap", "Sekunden Abstand, in dem mehrere Fahrzeuge nacheinander losfahren, 0 = alle zugleich", Kind.INTEGER, 0, 30),
            system("Einsatztempo", "speed.capped", "Fahrzeuge halten ihr Höchsttempo ein, ohne Sonderrechte auch das erlaubte", Kind.BOOLEAN, 0, 1),
            system("Einsatztempo", "speed.smooth", "Fahrzeuge fahren an, bremsen vor Kurven, Kreuzungen und Ampeln und rollen am Ziel aus", Kind.BOOLEAN, 0, 1),
            system("Einsatztempo", "speed.car", "Höchsttempo mit Sonderrechten in km/h: Pkw und Motorräder. Einzelne Fahrzeuge stellst du unter Inhalte ein", Kind.INTEGER, 20, 300),
            system("Einsatztempo", "speed.carNormal", "Höchsttempo ohne Sonderrechte in km/h: Pkw und Motorräder", Kind.INTEGER, 20, 300),
            system("Einsatztempo", "speed.van", "Höchsttempo mit Sonderrechten in km/h: Transporter, Kleinbusse und Rettungswagen. Einzelne Fahrzeuge stellst du unter Inhalte ein", Kind.INTEGER, 20, 300),
            system("Einsatztempo", "speed.vanNormal", "Höchsttempo ohne Sonderrechte in km/h: Transporter, Kleinbusse und Rettungswagen", Kind.INTEGER, 20, 300),
            system("Einsatztempo", "speed.truck", "Höchsttempo mit Sonderrechten in km/h: Lkw und Löschfahrzeuge. Einzelne Fahrzeuge stellst du unter Inhalte ein", Kind.INTEGER, 20, 300),
            system("Einsatztempo", "speed.truckNormal", "Höchsttempo ohne Sonderrechte in km/h: Lkw und Löschfahrzeuge", Kind.INTEGER, 20, 300),
            system("Einsatztempo", "speed.heavy", "Höchsttempo mit Sonderrechten in km/h: Drehleitern, Kräne und Wechsellader. Einzelne Fahrzeuge stellst du unter Inhalte ein", Kind.INTEGER, 20, 300),
            system("Einsatztempo", "speed.heavyNormal", "Höchsttempo ohne Sonderrechte in km/h: Drehleitern, Kräne und Wechsellader", Kind.INTEGER, 20, 300),
            system("Spielablauf", "missions.radiusMeters", "Einsatzradius um eine Wache in Metern", Kind.INTEGER,
                    1000, 50_000),
            system("Spielablauf", "missions.maxRoadKm", "Alarmierung von Bodenfahrzeugen höchstens so viele km weit (Luftlinie), Luftfahrzeuge unbegrenzt",
                    Kind.INTEGER, 10, 250),
            system("Spielablauf", "missions.expireHours", "Einsätze verschwinden, wenn sich so viele Stunden niemand darum kümmert", Kind.INTEGER, 1, 168),
            system("Spielablauf", "missions.sharedExpireHours", "Für den Verbund freigegebene Einsätze verschwinden nach so vielen Stunden ohne Bearbeitung", Kind.INTEGER, 1, 336),
            system("Spielablauf", "missions.activeMinutes", "Neue Einsätze bis so viele Minuten nach dem Abmelden",
                    Kind.INTEGER, 1, 1440),
            system("Spielablauf", "stats.responseMinutes", "Hilfsfrist in Minuten", Kind.INTEGER, 1, 60),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.fireMinSeconds", "Berufsfeuerwehr: kürzeste in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.fireMaxSeconds", "Berufsfeuerwehr: längste in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.emsMinSeconds", "Rettungsdienst: kürzeste in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.emsMaxSeconds", "Rettungsdienst: längste in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.policeMinSeconds", "Polizei, Bundespolizei und Zoll: kürzeste in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.policeMaxSeconds", "Polizei, Bundespolizei und Zoll: längste in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.otherMinSeconds", "THW, Wasser-, Berg- und Seenotrettung, Kampfmittelräumdienst, Abschleppdienst: kürzeste in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.otherMaxSeconds", "THW, Wasser-, Berg- und Seenotrettung, Kampfmittelräumdienst, Abschleppdienst: längste in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.bundeswehrMinSeconds", "Bundeswehr: kürzeste in Sekunden", Kind.INTEGER, 0, 3600),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.bundeswehrMaxSeconds", "Bundeswehr: längste in Sekunden", Kind.INTEGER, 0, 3600),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.standbyMinSeconds", "Bundeswehr, Sofortbereitschaft und Rettungsflieger: kürzeste in Sekunden", Kind.INTEGER, 0, 3600),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.standbyMaxSeconds", "Bundeswehr, Sofortbereitschaft und Rettungsflieger: längste in Sekunden", Kind.INTEGER, 0, 3600),
            system("Bundeswehr", "aid.seconds", "Amtshilfe: Sekunden bis zur Genehmigung", Kind.INTEGER, 0, 3600),
            system("Bundeswehr", "aid.liaisonSeconds", "Amtshilfe mit eigenem Verbindungskommando in Sekunden", Kind.INTEGER, 0, 3600),
            system("Bundeswehr", "aid.majorSeconds", "Amtshilfe bei Großlagen und Verbundseinsätzen in Sekunden", Kind.INTEGER, 0, 3600),
            system("Bundeswehr", "aid.standby", "Sofortbereitschaft: so viele Fahrzeuge je Kaserne, mindestens aber die Hälfte aller", Kind.INTEGER, 0, 100),
            system("Bundeswehr", "aid.convoySpeed", "Kolonne mit Feldjägern: Tempo im Vergleich zum langsamsten Fahrzeug, 100 % = keine Kolonnen", Kind.FACTOR, 1, 3),
            system("Kontrollen, Streifen, Übungen", "checkpoint.maxMinutes", "Kontrollstelle: längste Dauer in Minuten", Kind.INTEGER, 30, 480),
            system("Kontrollen, Streifen, Übungen", "checkpoint.maxOpen", "Kontrollstelle: so viele darf ein Spieler zugleich haben", Kind.INTEGER, 1, 20),
            system("Kontrollen, Streifen, Übungen", "checkpoint.findMinutes", "Kontrollstelle: im Mittel ein Fund alle so viele Minuten, 0 = nie", Kind.INTEGER, 0, 240),
            system("Kontrollen, Streifen, Übungen", "checkpoint.findMaxCredits", "Funde und Beobachtungen: höchste Vergütung des neuen Einsatzes", Kind.INTEGER, 0, 100000),
            system("Kontrollen, Streifen, Übungen", "patrol.findMinutes", "Streifenfahrt: im Mittel fällt alle so viele Minuten etwas auf, 0 = nie", Kind.INTEGER, 0, 240),
            system("Kontrollen, Streifen, Übungen", "exercise.perDay", "Übungen je Spieler und Tag", Kind.INTEGER, 1, 50),
            number("Einnahmen", "checkpoint.creditsPerMinute", "Kontrollstelle: Credits je Fahrzeug und Minute", 1000),
            system("Staus und Sperrungen", "traffic.motorwayJams", "Autobahn: so viele Staus zugleich im Schnitt der Woche in ganz Deutschland, im Berufsverkehr rund dreimal so viele, 0 = keine", Kind.INTEGER, 0, 250),
            system("Staus und Sperrungen", "traffic.motorwayLength", "Autobahn: mittlere Länge eines Staus in Kilometern", Kind.DECIMAL, 0.2, 20),
            system("Staus und Sperrungen", "traffic.motorwayMinutes", "Autobahn: mittlere Dauer eines Staus in Minuten", Kind.INTEGER, 5, 720),
            system("Staus und Sperrungen", "traffic.perHour", "Innenstadt: neue Störungen je anwesendem Spieler und Stunde, 0 = keine", Kind.DECIMAL, 0, 60),
            system("Staus und Sperrungen", "traffic.maxNearby", "Innenstadt: höchstens so viele Störungen zugleich in einer Gegend", Kind.INTEGER, 0, 50),
            system("Staus und Sperrungen", "traffic.cityPopulation", "Innenstadt: nur in Orten ab so vielen Einwohnern", Kind.INTEGER, 1, 1000000),
            system("Staus und Sperrungen", "traffic.closureShare", "Innenstadt: davon Sperrungen in Prozent, der Rest sind Staus", Kind.INTEGER, 0, 100),
            system("Staus und Sperrungen", "traffic.maxMinutes", "Innenstadt: eine Störung dauert höchstens so viele Minuten", Kind.INTEGER, 5, 720),
            system("Staus und Sperrungen", "traffic.jamFactor", "Im Stau dauert die Strecke so viel länger, mit Blaulicht deutlich weniger", Kind.DECIMAL, 1, 20),
            system("Staus und Sperrungen", "traffic.redLightShare", "Rote Ampeln ohne Blaulicht: so viele Ampeln in Prozent zeigen gerade Rot, 0 = keine Wartezeiten", Kind.INTEGER, 0, 100),
            system("Staus und Sperrungen", "traffic.redLightSeconds", "Rote Ampeln ohne Blaulicht: längste Wartezeit in Sekunden", Kind.INTEGER, 0, 300),
            system("Besondere Abläufe", "procedure.closureSeconds", "Bahnstrecke sperren ohne Polizei in Sekunden, 0 = nie sperren", Kind.INTEGER, 0, 3600),
            system("Besondere Abläufe", "procedure.closurePoliceSeconds", "Bahnstrecke sperren mit der Polizei in Sekunden", Kind.INTEGER, 1, 3600),
            system("Besondere Abläufe", "procedure.closureRailSeconds", "Bahnstrecke sperren mit Bundespolizei oder Notfallmanager in Sekunden", Kind.INTEGER, 1, 3600),
            system("Besondere Abläufe", "procedure.searchShare", "Suche: Anteil an der Dauer des Einsatzes", Kind.FACTOR, 0, 0.9),
            system("Besondere Abläufe", "procedure.secureShare", "Bombe: Anteil für den Sperrkreis", Kind.FACTOR, 0, 0.9),
            system("Besondere Abläufe", "procedure.evacuateShare", "Bombe: Anteil für die Evakuierung", Kind.FACTOR, 0, 0.9),
            system("Besondere Abläufe", "procedure.defuseShare", "Bombe: Anteil für die Entschärfung", Kind.FACTOR, 0, 0.9),
            system("Besondere Abläufe", "procedure.chaseSeconds", "Verfolgung: So lange müssen genug Streifen dranbleiben, in Sekunden, 0 = keine Verfolgungen", Kind.INTEGER, 0, 1800),
            system("Besondere Abläufe", "procedure.chaseMaxSeconds", "Verfolgung: Spätestens dann gibt der Fahrer auf, in Sekunden", Kind.INTEGER, 60, 3600),
            system("Absicherungen und Krankentransporte", "transport.missionFactor", "Krankentransporte kommen so viel häufiger vor", Kind.FACTOR, 0, 20),
            system("Absicherungen und Krankentransporte", "guard.missionFactor", "Absicherungen kommen so viel häufiger vor", Kind.FACTOR, 0, 20),
            system("Absicherungen und Krankentransporte", "guard.longShare", "Anteil der Absicherungen, die Fahrzeuge lange binden", Kind.FACTOR, 0, 1),
            system("Absicherungen und Krankentransporte", "guard.fleet", "Lange Absicherung nur, wenn der Spieler so viele Fahrzeuge je nötigem hat", Kind.INTEGER, 0, 100),
            system("Absicherungen und Krankentransporte", "guard.minMinutes", "Lange Absicherung: mindestens so viele Minuten", Kind.INTEGER, 1, 600),
            system("Absicherungen und Krankentransporte", "guard.maxMinutes", "Lange Absicherung: höchstens so viele Minuten", Kind.INTEGER, 1, 600),
            system("Einsatzplanung", "plans.offers", "So viele neue Aufträge liegen einem Spieler zugleich vor, 0 = keine neuen", Kind.INTEGER, 0, 20),
            system("Einsatzplanung", "plans.everyMinutes", "Ein weiterer Auftrag kommt frühestens nach so vielen Minuten", Kind.INTEGER, 1, 1440),
            system("Einsatzplanung", "plans.maxAccepted", "So viele Aufträge kann ein Spieler zugleich zusagen", Kind.INTEGER, 1, 50),
            system("Einsatzplanung", "plans.leadHours", "Aufträge beginnen höchstens so viele Stunden im Voraus", Kind.INTEGER, 1, 72),
            system("Einsatzplanung", "plans.minMinutes", "Geplante Absicherung: mindestens so viele Minuten", Kind.INTEGER, 1, 600),
            system("Einsatzplanung", "plans.maxMinutes", "Geplante Absicherung: höchstens so viele Minuten", Kind.INTEGER, 1, 600),
            system("Lagetafel", "board.shiftMinutes", "So viele Minuten vergehen im Schnitt bis zur nächsten Lagemeldung", Kind.INTEGER, 1, 240),
            system("Lagetafel", "board.tasks", "So viele Aufgaben gibt es höchstens je eigenem Einsatz (Großlagen dreimal, globale Lagen sechsmal so viele), 0 = keine", Kind.INTEGER, 0, 50),
            system("Lagetafel", "board.tasksPerDay", "So viele gelöste Aufgaben bringen einem Spieler in 24 Stunden Credits", Kind.INTEGER, 0, 1000),
            system("Lagetafel", "board.taskSpeedPercent", "Großlagen: Um so viel Prozent verkürzt eine gelöste Aufgabe die restliche Arbeit", Kind.INTEGER, 0, 50),
            number("Einnahmen", "board.bonusPercent", "Lagetafel: Zuschlag in Prozent, wenn die Fahrzeuge durchgehend richtig verteilt sind", 200),
            number("Einnahmen", "board.taskCredits", "Lagetafel: Credits für eine gelöste Aufgabe", 1000000),
            number("Einnahmen", "plans.bonusPercent", "Einsatzplanung: Zuschlag in Prozent, wenn vorher alles Nötige eingeteilt war", 200),
            number("Einnahmen", "plans.reliefPercent", "Ablösung: Zuschlag in Prozent, wenn der Wechsel ohne Lücke klappt", 200),
            number("Einnahmen", "clinic.walkInCredits", "Klinik: Credits je leichtem Fall, der von selbst kommt (mittel 1,5-fach, schwer 2-fach)", 100_000),
            number("Einnahmen", "clinic.rehabCredits", "Klinik: Credits je Patient in der Reha", 100_000),
            number("Einnahmen", "clinic.transferCredits", "Klinik: Credits zusätzlich nach einer Verlegung", 100_000),
            number("Einnahmen", "guard.creditsPerMinute", "Lange Absicherung: Credits je nötigem Fahrzeug und Minute", 1000),
            system("Fehlalarme", "surprises.falseShare", "Anteil der Einsätze, die sich als Fehlalarm herausstellen", Kind.FACTOR, 0, 1),
            system("Fehlalarme", "surprises.mildShare", "Anteil der Einsätze, die harmloser sind als gemeldet", Kind.FACTOR, 0, 1),
            system("Fehlalarme", "surprises.worseShare", "Anteil der Einsätze, die schlimmer sind als gemeldet", Kind.FACTOR, 0, 1),
            factor("Einnahmen", "surprises.falseCredits", "Fehlalarm: Anteil der Vergütung", 0, 1),
            factor("Einnahmen", "surprises.mildCredits", "Harmloser als gemeldet: Anteil der Vergütung", 0, 1),
            factor("Einnahmen", "missions.extraBonus", "Zuschlag je willkommener Hilfe (Abschleppdienst, Krisenintervention, Betreuung, Atemschutz-Nachschub)", 0, 2),
            factor("Einnahmen", "customs.findShare", "Zoll: Wahrscheinlichkeit einer Sicherstellung", 0, 1),
            factor("Einnahmen", "customs.findBonus", "Zoll: Prämie dafür im Verhältnis zur Vergütung", 0, 5),
            system("Wetter", "weather.slowdown", "So viel langsamer wird es bei Glatteis oder Sturmflug höchstens", Kind.FACTOR, 0, 0.7),
            system("Wetter", "weather.missionFactor", "Passende Einsätze kommen bei ihrem Wetter so viel häufiger vor", Kind.FACTOR, 1, 20),
            new Definition(Page.SYSTEM, "Wetter", "weather.fixed", "Wetter für alle", Kind.CHOICE, 0, 9,
                    List.of("wechselt von selbst", "klar", "bewölkt", "Regen", "Sturm", "Gewitter", "Schnee", "Glatteis", "Nebel", "Hitze")),
            system("Funktionen", "feature.weather", "Wetter", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.map3d", "3D-Karte zum Zuschalten, lädt Gebäude und Gelände von OpenFreeMap und Tilezen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.traffic", "Staus und Sperrungen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.checkpoints", "Kontrollstellen, die Spieler selbst einrichten", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.exercises", "Übungen, die Spieler selbst ansetzen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.missionBoards", "Lagetafel mit Aufgaben bei Absicherungen, Großlagen und globalen Lagen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.missionPlans", "Einsatzplanung: Aufträge vorher annehmen, Fahrzeuge einteilen und ablösen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.patrols", "Streifenfahrten auf eigenen Strecken", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.surprises", "Fehlalarme und Lagen, die anders sind als gemeldet", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.procedures", "Bahnstrecken sperren, Suchgebiete, Bombenentschärfung in Abschnitten", Kind.BOOLEAN, 0, 1),
            system("Ausrückzeit hauptamtlicher Wachen", "turnout.containerSeconds", "Abrollbehälter aufziehen, auf jeder Wache, in Sekunden",
                    Kind.INTEGER, 0, 300),
            system("Voralarm", "turnout.prealertMinutes", "So viele Minuten wartet eine voralarmierte Besatzung höchstens am Fahrzeug, 0 schaltet den Voralarm ab",
                    Kind.INTEGER, 0, 15),
            system("Ehrenamtliche Wachen", "volunteer.turnoutMinSeconds", "Kürzeste Ausrückzeit in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ehrenamtliche Wachen", "volunteer.turnoutMaxSeconds", "Längste Ausrückzeit in Sekunden",
                    Kind.INTEGER, 0, 900),
            system("Ehrenamtliche Wachen", "volunteer.dutyMinSeconds", "Kürzeste Ausrückzeit während eines Dienstes",
                    Kind.INTEGER, 0, 900),
            system("Ehrenamtliche Wachen", "volunteer.dutyMaxSeconds", "Längste Ausrückzeit während eines Dienstes",
                    Kind.INTEGER, 0, 900),
            system("Ehrenamtliche Wachen", "volunteer.available",
                    "Anteil der Leute, die bei jedem Alarm mindestens kommen", Kind.FACTOR, 0, 1),
            system("Ehrenamtliche Wachen", "volunteer.redLights",
                    "Anteil der Kreuzungen, an denen Leute auf dem Weg zur Wache Rot haben", Kind.FACTOR, 0, 1),
            system("Ehrenamtliche Wachen", "volunteer.minBreathing",
                    "Atemschutzgeräteträger, die ein Feuerwehrfahrzeug zum Ausrücken braucht", Kind.INTEGER, 0, 9),
            system("Ehrenamtliche Wachen", "volunteer.watchHours",
                    "So viele Stunden hat eine Führungskraft Führungsdienst, dann ist die nächste dran, 0 schaltet ihn ab", Kind.INTEGER, 0, 168),
            system("Ehrenamtliche Wachen", "volunteer.pauseMinutes",
                    "Minuten im Status 6, wenn sich keine Besatzung findet", Kind.INTEGER, 1, 120),
            system("Ehrenamtliche Wachen", "volunteer.switchHours",
                    "Stunden zwischen zwei Wechseln zwischen Ehrenamt und Hauptamt", Kind.INTEGER, 0, 720),
            system("Nacht", "night.from", "Beginn (Stunde)", Kind.INTEGER, 0, 23),
            system("Nacht", "night.to", "Ende (Stunde)", Kind.INTEGER, 0, 23),
            system("Nacht", "night.speedFactor", "Fahrtempo nachts im Vergleich zum Tag (ohne Blaulicht nie schneller als am Tag)", Kind.FACTOR, 0.5, 2),
            system("Nacht", "night.missionsFactor", "Häufigkeit neuer Einsätze nachts im Vergleich zum Tag",
                    Kind.FACTOR, 0.1, 3),
            system("Verbünde", "alliance.maxMembers", "Höchstzahl der Mitglieder", Kind.INTEGER, 2, 500),
            system("Verbünde", "alliance.ownerShare", "Fester Anteil des Besitzers bei Verbundseinsätzen",
                    Kind.FACTOR, 0, 1),
            system("Verbünde", "alliance.adPricePerDay", "Werbung auf Discord: Credits je Tag aus der Verbundskasse", Kind.INTEGER, 0, 100_000_000),
            system("Verbünde", "alliance.adPerDay", "Werbung auf Discord: Nachrichten je Tag", Kind.INTEGER, 1, 24),
            system("Verbünde", "alliance.adMaxDays", "Werbung auf Discord: höchstens so viele Tage", Kind.INTEGER, 1, 30),
            system("Verbünde", "alliance.projectPrice", "Verbandsprojekte: Grundpreis. Stufe 1 kostet ihn einmal, Stufe 2 dreimal, Stufe 3 sechsmal", Kind.INTEGER, 0, 100_000_000),
            system("Verbünde", "alliance.projectPercent", "Verbandsprojekte: Prozent schneller je Stufe", Kind.DECIMAL, 0, 20),
            system("Verbünde", "alliance.projectStages", "Verbandsprojekte: Stufen je Projekt", Kind.INTEGER, 0, 20),
            system("Verbünde", "alliance.boosterPrice", "Verbandsbooster aus der Kasse: Credits je Stunde", Kind.INTEGER, 0, 100_000_000),
            system("Verbünde", "alliance.boosterPricePerMember", "Verbandsbooster aus der Kasse: zusätzlich je Mitglied und Stunde", Kind.INTEGER, 0, 10_000_000),
            system("Verbünde", "alliance.boosterMaxHours", "Verbandsbooster aus der Kasse: höchstens so viele Stunden auf einmal", Kind.INTEGER, 1, 48),
            system("Verbünde", "alliance.starterMax", "Startpaket für neue Mitglieder: höchstens so viele Credits", Kind.INTEGER, 0, 100_000_000),
            system("Verbünde", "alliance.starterPerDay", "Startpaket für neue Mitglieder: höchstens so viele je Verbund in 24 Stunden", Kind.INTEGER, 0, 500),
            system("Verbünde", "alliance.grantMaxPercent", "Zuschuss für ein Fahrzeug: höchstens so viel Prozent des Preises", Kind.INTEGER, 1, 100),
            system("Verbünde", "alliance.grantDays", "Zuschuss für ein Fahrzeug: Tage, bis er verfällt", Kind.INTEGER, 1, 60),
            system("Verbünde", "alliance.grantMinDays", "Zuschuss für ein Fahrzeug: so viele Tage muss ein Mitglied im Verbund sein", Kind.INTEGER, 0, 90),
            system("Verbünde", "alliance.grantPerWeek", "Zuschuss für ein Fahrzeug: höchstens so viele Credits je Mitglied in 7 Tagen", Kind.INTEGER, 1, 1_000_000_000),
            system("Verbünde", "alliance.goalDays", "Wochenziel: Laufzeit in Tagen", Kind.INTEGER, 1, 31),
            system("Verbünde", "alliance.goalMinimum", "Wochenziel: so viel muss ein Ziel mindestens verlangen", Kind.INTEGER, 1, 10_000),
            system("Verbünde", "alliance.goalMaxPool", "Wochenziel: höchste Prämie in Credits", Kind.INTEGER, 100, 1_000_000_000),
            system("Verbünde", "alliance.missionKm", "Freigegebene Einsätze anderer sieht man bis zu dieser Entfernung von der eigenen Wache (km, 0 = alle)", Kind.INTEGER, 0, 2000),
            system("Verbünde", "alliance.thwMissionKm", "Dasselbe für THW-Einsätze, gilt für alle mit einem THW-Gebäude (km, 0 = alle). Ist die allgemeine Grenze größer, zählt sie", Kind.INTEGER, 0, 2000),
            system("Verbünde", "alliance.maxMajors", "Gleichzeitige Großlagen", Kind.INTEGER, 1, 10),
            system("Verbünde", "alliance.majorMinMembers", "Mitglieder für eine Großlage", Kind.INTEGER, 1, 50),
            system("Verbünde", "alliance.majorCooldownMinutes", "Minuten zwischen zwei Großlagen", Kind.INTEGER,
                    0, 10_080),
            system("Verbünde", "alliance.eventMaxMinutes", "Verbandsevents: höchstens so viele Minuten", Kind.INTEGER, 10, 1440),
            system("Verbünde", "alliance.eventIntervalSeconds", "Verbandsevents: Sekunden zwischen zwei Einsätzen", Kind.INTEGER, 20, 3600),
            system("Verbünde", "alliance.eventMaxOpen", "Verbandsevents: höchstens so viele offene Einsätze gleichzeitig", Kind.INTEGER, 1, 200),
            system("Verbünde", "alliance.eventMaxRadiusKm", "Verbandsevents: größter Umkreis in km", Kind.INTEGER, 1, 300),
            system("Verbünde", "alliance.eventMinMembers", "Verbandsevents: nötige Mitglieder", Kind.INTEGER, 1, 50),
            system("Verbünde", "alliance.eventCooldownHours", "Verbandsevents: Stunden Pause nach einem Event", Kind.INTEGER, 0, 720),
            number("Kosten", "alliance.eventCostPerMinute", "Verbandsevents: Credits je Minute aus der Verbundskasse", 10_000_000),
            system("Verbünde", "alliance.eventBonusPercent", "Verbandsevents: Aufschlag auf die Vergütung in Prozent", Kind.INTEGER, 0, 1000),
            system("Verbünde", "alliance.eventLeftoverMinutes", "Verbandsevents: Minuten, die Einsätze ohne Fahrzeuge nach dem Ende bleiben", Kind.INTEGER, 0, 1440),
            system("Globale Großschadenslagen", "global.auto", "Von selbst starten, sobald genug Spieler aktiv sind", Kind.BOOLEAN, 0, 1),
            system("Globale Großschadenslagen", "global.everywhere", "Ort automatischer Lagen in ganz Deutschland auslosen, sonst nahe der Wache eines aktiven Spielers", Kind.BOOLEAN, 0, 1),
            system("Globale Großschadenslagen", "global.intervalHours", "Automatischer Start frühestens so viele Stunden nach der letzten",
                    Kind.INTEGER, 1, 720),
            system("Globale Großschadenslagen", "global.minPlayers", "Aktive Spieler für einen automatischen Start", Kind.INTEGER, 1, 1000),
            system("Globale Großschadenslagen", "global.playersPerStep", "Umfang: je so viele aktive Spieler einmal die Vorlage",
                    Kind.INTEGER, 1, 100),
            system("Globale Großschadenslagen", "global.max", "Gleichzeitig laufende Lagen", Kind.INTEGER, 1, 5),
            system("Globale Großschadenslagen", "global.expireHours", "Eine Lage endet spätestens nach so vielen Stunden", Kind.INTEGER, 1, 168),
            system("Globale Großschadenslagen", "global.maxRoadKm", "Bodenfahrzeuge höchstens so viele km weit (Luftlinie), 0 = unbegrenzt",
                    Kind.INTEGER, 0, 1000),
            system("Globale Großschadenslagen", "staging.autoEngage", "Zum Beginn rücken alle Fahrzeuge aus dem Bereitstellungsraum von selbst aus", Kind.BOOLEAN, 0, 1),
            system("Globale Großschadenslagen", "global.stagingHours", "Bereitstellungsraum so viele Stunden vor Beginn offen, 0 = erst mit dem Beginn",
                    Kind.INTEGER, 0, 72),
            system("Spielablauf", "staging.max", "Eigene Bereitstellungsräume je Spieler", Kind.INTEGER, 1, 20),
            system("Spielablauf", "cover.minMinutes", "Wachbesetzung: Eine Wache gilt als leer, wenn ihr letztes Fahrzeug so viele Minuten im Einsatz ist", Kind.INTEGER, 0, 240),
            system("Spielablauf", "cover.maxKm", "Wachbesetzung: Aushelfen dürfen Wachen bis zu so viele Kilometer Luftlinie entfernt", Kind.INTEGER, 1, 300),
            system("Spielablauf", "blueprints.max", "Baupläne für echte Wachen, die ein Spieler zugleich haben kann", Kind.INTEGER, 1, 100),
            system("Spielablauf", "sites.max", "Vorgemerkte Bauplätze je Spieler", Kind.INTEGER, 1, 1000),
            new Definition(Page.SYSTEM, "Klinikbetrieb", "clinic.walkInsPerHour", "Patienten, die je Stunde und 10 Betten von selbst kommen, 0 = keine", Kind.DECIMAL, 0, 60),
            system("Klinikbetrieb", "clinic.walkInMinutes", "Übliche Behandlungszeit dieser Patienten in Minuten", Kind.INTEGER, 1, 600),
            system("Klinikbetrieb", "clinic.walkInShare", "So viele von ihnen sind höchstens zugleich da, in Prozent der Betten", Kind.INTEGER, 1, 300),
            system("Klinikbetrieb", "clinic.maxWaitMinutes", "Längste Wartezeit auf einen Bereich in Minuten", Kind.INTEGER, 0, 120),
            system("Klinikbetrieb", "clinic.transferKm", "Verlegung höchstens so viele Kilometer weit", Kind.INTEGER, 1, 1000),
            system("Klinikbetrieb", "clinic.activeHours", "Patienten kommen, solange jemand in den letzten Stunden gespielt hat", Kind.INTEGER, 1, 720),
            system("Klinikbetrieb", "clinic.rehabPercent", "Anschlussreha: So viel Prozent der passenden Patienten gehen danach in die Reha, 0 = niemand", Kind.INTEGER, 0, 100),
            system("Klinikbetrieb", "clinic.rehabMinutes", "Anschlussreha: Dauer in Minuten", Kind.INTEGER, 1, 1440),
            system("Klinikbetrieb", "clinic.groupMax", "Klinikgruppe: So viele weitere Häuser zählen höchstens für die Vorteile, 0 = keine Klinikgruppen", Kind.INTEGER, 0, 50),
            system("Klinikbetrieb", "clinic.groupWalkIns", "Klinikgruppe: Je weiterem Haus kommen so viel Prozent mehr Patienten von selbst", Kind.INTEGER, 0, 50),
            system("Klinikbetrieb", "clinic.groupSpeed", "Klinikgruppe: Je weiterem Haus geht jede Behandlung so viel Prozent schneller", Kind.INTEGER, 0, 20),
            system("Klinikbetrieb", "clinic.keepDays", "Entlassene Patienten bleiben so viele Tage in der Liste", Kind.INTEGER, 1, 60),
            system("Klinikbetrieb", "announce.handoverPercent", "Voranmeldung: Dauer der Übergabe, wenn der Bereich bereitsteht, in Prozent der üblichen", Kind.INTEGER, 10, 100),
            system("Klinikbetrieb", "announce.bonusPercent", "Voranmeldung: Aufschlag auf die Transportvergütung, wenn der Bereich bereitsteht, in Prozent", Kind.INTEGER, 0, 100),
            system("Klinikbetrieb", "announce.forcedPercent", "Dauer der Übergabe in einer abgemeldeten Klinik in Prozent der üblichen", Kind.INTEGER, 100, 1000),
            system("Klinikbetrieb", "announce.closuresPerDay", "So oft meldet sich eine Klinik am Tag im Schnitt von selbst ab, 0 = nie", Kind.DECIMAL, 0, 24),
            system("Klinikbetrieb", "announce.closureMinutes", "So viele Minuten bleibt sie dann abgemeldet", Kind.INTEGER, 1, 1440),
            system("Fahrzeugmarkt", "trade.minPercent", "Niedrigster Preis in Prozent des heutigen Kaufpreises", Kind.INTEGER, 0, 100),
            system("Fahrzeugmarkt", "trade.maxPercent", "Höchster Preis in Prozent des heutigen Kaufpreises, nie mehr als selbst bezahlt", Kind.INTEGER, 1, 100),
            system("Einsatzbereitschaft", "restock.minSeconds", "Feuerwehrfahrzeuge füllen nur nach Einsätzen ab so vielen Sekunden Dauer auf, kürzere kosten keine Zeit", Kind.INTEGER, 0, 86_400),
            system("Einsatzbereitschaft", "restock.waterMinutes", "Wasser auffüllen nach einem Brand, Minuten auf der Wache", Kind.DECIMAL, 0, 120),
            system("Einsatzbereitschaft", "restock.hoseMinutes", "Schläuche tauschen nach einem Brand, Minuten auf der Wache", Kind.DECIMAL, 0, 120),
            system("Einsatzbereitschaft", "restock.breathingMinutes", "Atemschutzgeräte tauschen, Minuten auf der Wache", Kind.DECIMAL, 0, 120),
            system("Einsatzbereitschaft", "restock.breathingSeats", "Atemschutzgeräte tauschen nur Fahrzeuge mit mindestens so vielen Sitzplätzen", Kind.INTEGER, 1, 20),
            system("Einsatzbereitschaft", "restock.disinfectionMinutes", "Desinfektion nach einem ansteckenden Patienten, Minuten auf der Wache", Kind.DECIMAL, 0, 120),
            system("Einsatzbereitschaft", "restock.supportPercent", "So viel Prozent schneller mit Schlauch- oder Atemschutzwerkstatt im Umkreis, beim Atemschutz auch mit einem GW-Atemschutz", Kind.INTEGER, 0, 100),
            system("Wartung und Pannen", "maintenance.intervalKm", "Nach so vielen gefahrenen Kilometern geht ein Fahrzeug bei der nächsten Rückkehr in die Werkstatt", Kind.INTEGER, 1, 1_000_000),
            system("Wartung und Pannen", "maintenance.serviceMinutes", "So viele Minuten dauert eine Wartung, 0 = keine Wartung", Kind.DECIMAL, 0, 1440),
            system("Wartung und Pannen", "maintenance.breakdownPercent", "Bei so viel Prozent der Anfahrten bleibt ein Fahrzeug liegen, 0 = nie", Kind.DECIMAL, 0, 100),
            system("Wartung und Pannen", "maintenance.overdueFactor", "So viel häufiger sind Pannen, wenn die Wartung überfällig ist", Kind.DECIMAL, 1, 100),
            system("Wartung und Pannen", "maintenance.strandedMinutes", "So viele Minuten steht es nach einer Panne auf der Straße, bevor es heimfährt", Kind.DECIMAL, 0, 120),
            system("Wartung und Pannen", "maintenance.repairMinutes", "So viele Minuten dauert danach die Reparatur auf der Wache", Kind.DECIMAL, 0, 1440),
            system("Wartung und Pannen", "maintenance.supportPercent", "So viel Prozent schneller für Feuerwehrfahrzeuge mit einem eigenen Feuerwehrtechnischen Zentrum im Umkreis", Kind.INTEGER, 0, 100),
            system("Brandwache und Nachschau", "watch.minSeconds", "Als größerer Brand gelten Einsätze ab so vielen Sekunden Dauer", Kind.INTEGER, 0, 86_400),
            system("Brandwache und Nachschau", "watch.minutes", "So viele Minuten bleibt eine Brandwache", Kind.INTEGER, 1, 600),
            system("Brandwache und Nachschau", "watch.creditsPerMinute", "Credits je Minute Brandwache", Kind.INTEGER, 0, 1000),
            system("Brandwache und Nachschau", "watch.checkPercent", "Nach so viel Prozent der größeren Brände ohne Brandwache steht eine Nachschau an, 0 = nie", Kind.DECIMAL, 0, 100),
            system("Brandwache und Nachschau", "watch.checkMinMinutes", "Nachschau frühestens so viele Minuten nach dem Brand", Kind.INTEGER, 0, 1440),
            system("Brandwache und Nachschau", "watch.checkMaxMinutes", "Nachschau spätestens so viele Minuten nach dem Brand", Kind.INTEGER, 0, 1440),
            system("Brandwache und Nachschau", "watch.checkSeconds", "Dauer der Nachschau vor Ort in Sekunden", Kind.INTEGER, 1, 86_400),
            system("Brandwache und Nachschau", "watch.checkCredits", "Credits für eine Nachschau", Kind.INTEGER, 0, 100_000),
            system("Brandwache und Nachschau", "watch.patienceMinutes", "Fährt niemand hin, erledigt sich die Nachschau nach so vielen Minuten, oder das Feuer flammt auf", Kind.INTEGER, 1, 1440),
            system("Brandwache und Nachschau", "watch.flarePercent", "Bei so viel Prozent der Nachschauen flammt das Feuer wieder auf, 0 = nie", Kind.DECIMAL, 0, 100),
            system("Brandwache und Nachschau", "watch.flareSeconds", "Dauer des wieder aufgeflammten Feuers in Sekunden", Kind.INTEGER, 1, 86_400),
            system("Brandwache und Nachschau", "watch.flareCredits", "Credits für das wieder aufgeflammte Feuer", Kind.INTEGER, 0, 100_000),
            system("Feuerwehrtechnisches Zentrum", "refit.maxTank", "Umrüsten: Löschwasser höchstens so viel Prozent mehr. Gilt für Fahrzeugtypen ohne eigenen Höchstwert, den stellst du unter Inhalte beim Fahrzeug ein", Kind.INTEGER, 0, 300),
            system("Feuerwehrtechnisches Zentrum", "refit.maxPump", "Umrüsten: Pumpenleistung höchstens so viel Prozent mehr. Gilt für Fahrzeugtypen ohne eigenen Höchstwert, den stellst du unter Inhalte beim Fahrzeug ein", Kind.INTEGER, 0, 300),
            system("Feuerwehrtechnisches Zentrum", "refit.maxLoad", "Umrüsten: Ladefläche höchstens so viel Prozent mehr. Gilt für Fahrzeugtypen ohne eigenen Höchstwert, den stellst du unter Inhalte beim Fahrzeug ein", Kind.INTEGER, 0, 300),
            system("Feuerwehrtechnisches Zentrum", "refit.maxSpeed", "Umrüsten: Tempo höchstens so viel Prozent mehr. Gilt für Fahrzeugtypen ohne eigenen Höchstwert, den stellst du unter Inhalte beim Fahrzeug ein", Kind.INTEGER, 0, 300),
            system("Feuerwehrtechnisches Zentrum", "refit.minutesPer10", "Umrüsten: Minuten in der Werkstatt je 10 Prozent mehr", Kind.INTEGER, 0, 720),
            system("Feuerwehrtechnisches Zentrum", "refit.minMinutes", "Umrüsten: mindestens so viele Minuten in der Werkstatt", Kind.INTEGER, 0, 720),
            system("Feuerwehrtechnisches Zentrum", "refit.maxMinutes", "Umrüsten: höchstens so viele Minuten in der Werkstatt", Kind.INTEGER, 1, 720),
            system("Feuerwehrtechnisches Zentrum", "ftz.radiusKm", "Schlauch- und Atemschutzwerkstatt wirken so viele Kilometer weit", Kind.INTEGER, 0, 1000),
            system("Feuerwehrtechnisches Zentrum", "ftz.hosePercent", "Schlauchwerkstatt: Feuerwehreinsätze gehen so viel Prozent schneller", Kind.INTEGER, 0, 100),
            system("Feuerwehrtechnisches Zentrum", "ftz.breathingPercent", "Atemschutzwerkstatt: so viel Prozent mehr Credits für Feuerwehreinsätze", Kind.INTEGER, 0, 100),
            system("Fahrzeugmarkt", "trade.minDays", "So viele Tage muss ein Mitglied im Verbund sein", Kind.INTEGER, 0, 90),
            system("Fahrzeugmarkt", "trade.perWeek", "Käufe und Verkäufe je Spieler in 7 Tagen", Kind.INTEGER, 0, 1000),
            system("Fahrzeugmarkt", "trade.loans", "Gleichzeitig geliehene oder verliehene Fahrzeuge je Spieler", Kind.INTEGER, 0, 100),
            system("Fahrzeugmarkt", "trade.loanDays", "Längster Verleih in Tagen", Kind.INTEGER, 1, 90),
            number("Bank", "bank.maxCredit", "Höchster Kredit", 1_000_000_000),
            number("Bank", "bank.perStation", "Kreditrahmen je fertigem Gebäude, bis zum höchsten Kredit", 1_000_000_000),
            new Definition(Page.ECONOMY, "Bank", "bank.interest7", "Zinsen in Prozent für 7 Tage", Kind.DECIMAL, 0, 100),
            new Definition(Page.ECONOMY, "Bank", "bank.interest14", "Zinsen in Prozent für 14 Tage", Kind.DECIMAL, 0, 100),
            new Definition(Page.ECONOMY, "Bank", "bank.interest30", "Zinsen in Prozent für 30 Tage", Kind.DECIMAL, 0, 100),
            new Definition(Page.ECONOMY, "Bank", "bank.lateFee", "Gebühr in Prozent auf den nicht gedeckten Teil einer Rate", Kind.DECIMAL, 0, 100),
            number("Bank", "bank.minStations", "Kredit erst ab so vielen Gebäuden", 100),
            number("Bank", "bank.minDays", "Kredit erst so viele Tage nach der Registrierung", 365),
            system("Kartengrenzen", "map.south", "Süden (Breitengrad)", Kind.DECIMAL, 47, 56),
            system("Kartengrenzen", "map.north", "Norden (Breitengrad)", Kind.DECIMAL, 47, 56),
            system("Kartengrenzen", "map.west", "Westen (Längengrad)", Kind.DECIMAL, 5, 16),
            system("Kartengrenzen", "map.east", "Osten (Längengrad)", Kind.DECIMAL, 5, 16),
            system("Organisationen", "feature.org.thw", "Katastrophenschutz (THW)", Kind.BOOLEAN, 0, 1),
            system("Organisationen", "feature.org.water", "Wasserrettung", Kind.BOOLEAN, 0, 1),
            system("Organisationen", "feature.org.mountain", "Bergrettung", Kind.BOOLEAN, 0, 1),
            system("Organisationen", "feature.org.sea", "Seenotrettung", Kind.BOOLEAN, 0, 1),
            system("Organisationen", "feature.org.bundeswehr", "Bundeswehr", Kind.BOOLEAN, 0, 1),
            system("Organisationen", "feature.org.federal-police", "Bundespolizei", Kind.BOOLEAN, 0, 1),
            system("Organisationen", "feature.org.customs", "Zoll", Kind.BOOLEAN, 0, 1),
            system("Organisationen", "feature.org.eod", "Kampfmittelräumdienst", Kind.BOOLEAN, 0, 1),
            system("Organisationen", "feature.org.towing", "Abschleppdienst", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.chat", "Verbundschat", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.allianceBuildings", "Verbundsgebäude bauen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.allianceMap", "Gebäude und Fahrzeuge der Verbundsmitglieder auf der Karte",
                    Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.majorMissions", "Großlagen starten", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.allianceEvents", "Verbandsevents starten", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.careers", "Laufbahn: Dienstgrade, Alter und Ruhestand des Personals", Kind.BOOLEAN, 0, 1),
            system("Laufbahn des Personals", "staff.yearDays", "Ein Lebensjahr dauert so viele Tage", Kind.INTEGER, 1, 365),
            system("Laufbahn des Personals", "staff.retireAge", "Ruhestand mit", Kind.INTEGER, 45, 80),
            system("Laufbahn des Personals", "staff.rankMissions", "Einsätze bis zum zweiten Dienstgrad, der dritte braucht viermal, der vierte neunmal so viele", Kind.INTEGER, 1, 1000),
            number("Einnahmen", "staff.promotionCredits", "Prämie je Beförderung einer Einsatzkraft", 100_000),
            system("Funktionen", "feature.allianceBoard", "Termine, Umfragen und Forum im Verbund", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.medals", "Auszeichnungen im Profil", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.blueprints", "Echte Wachen übernehmen: aus einer Fahrzeugliste wird ein Bauplan", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.sitePlans", "Wachen auf der Karte vorplanen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.vehicleTrade", "Fahrzeuge im Verbund verkaufen und verleihen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.clinics", "Klinikbetrieb mit Bereichen, eigenen Patienten und Verlegungen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.preannounce", "Schwere Fälle im Krankenhaus voranmelden, Kliniken können sich zeitweise abmelden", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.bank", "Bank mit Krediten", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.staffMoves", "Personal mit einem Fahrzeug auf eine andere Wache verlegen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.stationCover", "Wachbesetzung: leere Wachen melden und mit einem Fahrzeug aus der Nachbarschaft besetzen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.restock", "Nach größeren Bränden Wasser, Schläuche und Atemschutz auffüllen, nach ansteckenden Patienten desinfizieren", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.maintenance", "Wartung nach vielen Kilometern und seltene Pannen, Reservefahrzeuge springen ein", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.fireWatch", "Brandwache und Nachschau nach größeren Bränden, selten flammt das Feuer wieder auf", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.refits", "Fahrzeuge im Feuerwehrtechnischen Zentrum umrüsten", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.friends", "Freundesliste", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.globalMissions", "Globale Großschadenslagen für alle Spieler", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.allianceFunds", "Verbandsprojekte, Verbandsbooster aus der Kasse, Zuschüsse und Wochenziele", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.allianceAds", "Verbundswerbung auf Discord", Kind.BOOLEAN, 0, 1),
            system("Grafikpacks", "graphics.maxPacks", "Eigene Packs je Spieler", Kind.INTEGER, 1, 100),
            system("Grafikpacks", "graphics.maxImages", "Bilder je Spieler", Kind.INTEGER, 1, 1000),
            system("Grafikpacks", "graphics.maxMegabytes", "Speicher für Bilder je Spieler in MB, zählt auch im Backup", Kind.INTEGER, 1, 500),
            system("Grafikpacks", "graphics.maxLights", "Leuchten je Bild", Kind.INTEGER, 1, 40),
            system("Grafikpacks", "graphics.maxRotors", "Hubschrauber: Rotoren je Bild", Kind.INTEGER, 0, 10),
            system("Grafikpacks", "graphics.maxFrames", "Hubschrauber: weitere Bilder je Ansicht für den Flug", Kind.INTEGER, 0, 30),
            system("Videos der Spieler", "videos.maxFiles", "Hochgeladene Videos je Spieler", Kind.INTEGER, 1, 50),
            system("Videos der Spieler", "videos.maxMegabytes", "Größe eines Videos in MB", Kind.INTEGER, 1, 500),
            system("Videos der Spieler", "videos.totalMegabytes", "Speicher für die Videos aller Spieler zusammen in MB, zählt auch im Backup", Kind.INTEGER, 0, 1_000_000),
            system("Videos der Spieler", "videos.maxLinks", "Gespeicherte YouTube-Videos je Spieler", Kind.INTEGER, 1, 200),
            system("Soundpacks", "sounds.maxPacks", "Eigene Packs je Spieler", Kind.INTEGER, 1, 100),
            system("Soundpacks", "sounds.maxFiles", "Töne je Spieler", Kind.INTEGER, 1, 500),
            system("Soundpacks", "sounds.maxMegabytes", "Speicher für Töne je Spieler in MB, zählt auch im Backup", Kind.INTEGER, 1, 500),
            system("Soundpacks", "sounds.maxSeconds", "Längster Ton in Sekunden", Kind.INTEGER, 1, 60),
            system("Funktionen", "feature.soundPacks", "Soundpacks mit eigenen Tönen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.soundGallery", "Galerie der Soundpacks", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.dailyRewards", "Tägliche Belohnungen", Kind.BOOLEAN, 0, 1),
            system("E-Mail", "mail.christmas", "Bestätigungen und Newsletter ab dem 1. Dezember weihnachtlich gestalten", Kind.BOOLEAN, 0, 1),
            system("E-Mail", "mail.christmasExtraDays", "So viele Tage nach dem 26. Dezember bleiben sie weihnachtlich", Kind.INTEGER, 0, 11),
            system("Newsletter", "newsletter.updates", "Neue Versionen mit ihren Änderungen verschicken", Kind.BOOLEAN, 0, 1),
            system("Newsletter", "newsletter.updateHours", "Updates: höchstens ein Newsletter in so vielen Stunden, der nächste fasst alles zusammen", Kind.INTEGER, 0, 720),
            system("Newsletter", "newsletter.events", "Beginn von Events und besonderen Belohnungen verschicken", Kind.BOOLEAN, 0, 1),
            system("Newsletter", "newsletter.news", "Veröffentlichte Neuigkeiten verschicken", Kind.BOOLEAN, 0, 1),
            system("Newsletter", "newsletter.perMinute", "So viele E-Mails je Minute, dein Mailanbieter hat eigene Grenzen", Kind.INTEGER, 1, 200),
            system("Funktionen", "feature.treatmentPosts", "Mobile Behandlungsplätze an Einsatzstellen aufbauen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.staging", "Eigene Bereitstellungsräume einrichten", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.quests", "Tägliche, wöchentliche und monatliche Missionen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.milestones", "Meilensteine feiern: Danke auf Discord und Belohnung für alle", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.creatorCodes", "Creator-Codes eingeben und Belohnungen dafür", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.onlineList", "Liste, wer gerade im Spiel ist", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.boosters", "Booster einsetzen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.dispatchCenter", "Disponenten arbeiten für den Spieler", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.callTalk", "Eigene Fragen an den Anrufer", Kind.BOOLEAN, 0, 1),
            system("Eigene Einsätze der Spieler", "ownMissions.maxOwn", "So viele kann ein Spieler bauen", Kind.INTEGER, 1, 200),
            system("Eigene Einsätze der Spieler", "ownMissions.maxAdopted", "So viele kann ein Spieler aus der Galerie übernehmen", Kind.INTEGER, 1, 300),
            system("Eigene Einsätze der Spieler", "ownMissions.testsPerDay", "Probeläufe je Spieler und Tag", Kind.INTEGER, 0, 100),
            system("Eigene Einsätze der Spieler", "ownMissions.maxMinutes", "Längste Arbeit am Einsatzort in Minuten", Kind.INTEGER, 5, 240),
            system("Eigene Einsätze der Spieler", "ownMissions.missionFactor", "Freigegebene entstehen so viel öfter als gewöhnliche, 0 = nie", Kind.DECIMAL, 0, 20),
            factor("Einnahmen", "ownMissions.creditsFactor", "Eigene Einsätze der Spieler: berechnete Vergütung", 0, 10),
            number("Einnahmen", "ownMissions.reward", "Belohnung, wenn ein Einsatz eines Spielers ins Spiel für alle kommt", 10_000_000),
            system("Funktionen", "feature.ownMissions", "Eigene Einsätze der Spieler mit Galerie", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.graphicPacks", "Grafikpacks, eigene Symbole und Banner", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.imageSearch", "Bildersuche: freigegebene Bilder anderer Spieler übernehmen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.videoWindow", "Video-Fenster über der Karte: Video des Teams", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.playerVideos", "Video-Fenster über der Karte: eigene Videos hochladen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.youtubeVideos", "Video-Fenster über der Karte: YouTube-Videos", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.deviceData", "Spieler um technische Daten ihrer Geräte bitten, etwa Grafikkarte und Arbeitsspeicher. Gefragt wird nur, solange die Datenschutzerklärung veröffentlicht ist", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.newYear", "Neujahrsgruß: Das Team wünscht allen am 1. Januar um 0:00 Uhr ein frohes neues Jahr, im Spiel und auf Discord. Der Text steht ab dem 25. Dezember unter „Kommunikation“ bei den Pop-ups", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.runGame", "Einsatzlauf: kleines Laufspiel für die Zeit ohne Einsätze", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.streamDeck", "Stream Deck: Plugin verbinden und das Spiel mit Tasten bedienen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.graphicGallery", "Galerie der Grafikpacks", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.emergencyCalls", "Notrufabfrage", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "crewCalls.recorded", "Einzelruf: Besatzung antwortet mit den aufgenommenen Sätzen. Ist das aus, formuliert die KI frei, und ohne eigene "
                    + "Stimmen liest der Browser vor", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.crewCalls", "Einzelruf: Besatzungen rufen bei schwierigen Lagen selten an", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.radioVoice", "Lagemeldungen und Einzelrufe mit Stimme vorlesen", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.phoneVoice", "Anrufer und Besatzungen am Telefon sprechen lassen", Kind.BOOLEAN, 0, 1),
            system("Stimmen am Telefon", "speech.monthlyCharacters", "ElevenLabs: höchstens so viele Zeichen im Monat, 0 = nur schon Aufgenommenes", Kind.INTEGER, 0, 50_000_000),
            system("Stimmen am Telefon", "speech.perPlayerDay", "ElevenLabs: höchstens so viele neue Aufnahmen je Spieler und Tag", Kind.INTEGER, 1, 5_000),
            system("Stimmen am Telefon", "speech.keepDays", "Aufnahmen löschen, die so viele Tage niemand gehört hat", Kind.INTEGER, 1, 3_650),
            system("Anmeldung im Admin-Bereich", "admin.deviceDays", "So viele Tage gilt ein gemerktes Gerät ohne neuen Code, 0 = Merken ausschalten", Kind.INTEGER, 0, 90),
            system("Forum", "forum.minAgeHours", "So viele Stunden muss ein Konto alt sein, um im Forum zu schreiben", Kind.INTEGER, 0, 720),
            system("Forum", "forum.postsPerHour", "So viele Beiträge darf ein Spieler in der Stunde schreiben", Kind.INTEGER, 1, 500),
            system("Forum", "forum.topicsPerDay", "So viele Themen darf ein Spieler am Tag eröffnen", Kind.INTEGER, 1, 200),
            system("Forum", "forum.editHours", "So viele Stunden lassen sich eigene Beiträge ändern, 0 = immer", Kind.INTEGER, 0, 8_760),
            system("Funktionen", "feature.practice", "Übungsstadt für neue Spieler, die Bauplätze stehen unter „Texte“", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.staffTags", "Teamränge neben den Namen von Teammitgliedern zeigen", Kind.BOOLEAN, 0, 1),
            system("Discord", "discord.restore", "Beim Verknüpfen fragen, ob der Bot den Spieler auf einen anderen Server holen darf. Nur wer zustimmt, lässt sich nach einem Angriff zurückholen", Kind.BOOLEAN, 0, 1),
            system("Discord", "discord.unlinkOnLeave", "Wer den Server von sich aus verlässt, verliert seine Verknüpfung nach zehn Minuten", Kind.BOOLEAN, 0, 1),
            system("Discord", "discord.attackLeaves", "Verlassen in einer Stunde so viele Verknüpfte den Server, gilt das als Angriff und alle Verknüpfungen bleiben", Kind.INTEGER, 3, 1000),
            system("Funktionen", "discord.staffAccess", "Discord: Teamränge, die im Spiel Tickets lesen dürfen, sehen auf Discord auch Tickets und Protokolle. Leitung und Moderation sehen sie immer, Test-Moderatoren nur die Protokolle", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.tickets", "Neue Tickets", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.ticketAi", "KI antwortet in Tickets, bis das Team übernimmt", Kind.BOOLEAN, 0, 1),
            system("Funktionen", "feature.ticketRating", "Spieler bewerten erledigte Tickets", Kind.BOOLEAN, 0, 1),
            system("Aufräumen", "archive.months", "Nach so vielen Monaten werden beendete Einsätze und alte Buchungen gelöscht, 0 = nie, sonst mindestens 3. Laufbahn, Auszeichnungen und Preise ändern sich dadurch nicht", Kind.INTEGER, 0, 120),
            system("Tickets", "tickets.maxOpen", "So viele offene Tickets darf ein Spieler gleichzeitig haben", Kind.INTEGER, 1, 50),
            system("Tickets", "tickets.images", "So viele Bilder passen an eine Nachricht, 0 = keine", Kind.INTEGER, 0, 10),
            system("Tickets", "tickets.imageMb", "So groß darf ein Bild sein, in Megabyte", Kind.INTEGER, 1, 5),
            system("Tickets", "tickets.imageDays", "So viele Tage bleiben Bilder nach dem Erledigen gespeichert, 0 = für immer", Kind.INTEGER, 0, 3650),
            system("Tickets", "tickets.waitDays", "Nach so vielen Tagen ohne Antwort des Spielers schließt sich ein wartendes Ticket, 0 = nie", Kind.INTEGER, 0, 365),
            system("Tickets", "tickets.remindDays", "Nach so vielen Tagen wird der Spieler vorher erinnert, 0 = gar nicht", Kind.INTEGER, 0, 365),
            system("Tickets", "tickets.teamHours", "Nach so vielen Stunden ohne Antwort erinnert der Bot das Team auf Discord, 0 = nie", Kind.INTEGER, 0, 720),
            system("KI in Tickets", "tickets.aiAnswers", "So oft antwortet die KI höchstens in einem Ticket", Kind.INTEGER, 1, 50),
            system("KI in Tickets", "tickets.aiPerDay", "So viele Antworten der KI gibt es am Tag in allen Tickets zusammen", Kind.INTEGER, 1, 10_000),
            system("KI in Tickets", "tickets.aiPerPlayer", "So viele davon bekommt ein einzelner Spieler am Tag", Kind.INTEGER, 1, 10_000));

    private final GameSettings settings;
    private final Catalog catalog;
    private final ApplicationEventPublisher events;

    SettingsService(GameSettings settings, Catalog catalog, ApplicationEventPublisher events) {
        this.catalog = catalog;
        this.settings = settings;
        this.events = events;
    }

    private static Definition factor(String group, String key, String label, double min, double max) {
        return new Definition(Page.ECONOMY, group, key, label, Kind.FACTOR, min, max);
    }

    private static Definition number(String group, String key, String label, double max) {
        return new Definition(Page.ECONOMY, group, key, label, Kind.INTEGER, 0, max);
    }

    private static Definition system(String group, String key, String label, Kind kind, double min, double max) {
        return new Definition(Page.SYSTEM, group, key, label, kind, min, max);
    }

    /** Damit beantwortet der Fragen-Kanal auf Discord Fragen nach Zahlen. Technisches und die KI selbst bleiben außen vor. */
    @Override
    public List<Piece> pieces() {
        return DEFINITIONS.stream().filter(d -> !INTERNAL.contains(d.group) && !d.key.contains(".ai") && !d.key.startsWith("social.")).map(d -> new Piece(Piece.Source.SETTING, d.group, d.label + ": " + shown(d), 1)).toList();
    }

    /** Eine abgeschaltete Funktion hebt alles auf, was das Handbuch über sie sagt. */
    @Override
    public String always() {
        String off = DEFINITIONS.stream().filter(d -> d.group.equals("Funktionen") && !settings.getBoolean(d.key)).map(Definition::label)
                .collect(Collectors.joining("; "));
        String closed = DEFINITIONS.stream().filter(d -> d.group.equals("Organisationen") && !settings.getBoolean(d.key)).map(Definition::label)
                .collect(Collectors.joining("; "));
        return Stream.of(off.isEmpty() ? "" : "Diese Funktionen sind zurzeit abgeschaltet: " + off,
                closed.isEmpty() ? "" : "Diese Organisationen sind zurzeit abgeschaltet: " + closed).filter(s -> !s.isEmpty()).collect(Collectors.joining("\n"));
    }

    private String shown(Definition d) {
        JsonNode value = settings.get(d.key);
        NumberFormat format = NumberFormat.getInstance(Locale.GERMANY);
        return switch (d.kind) {
            case BOOLEAN -> value.asBoolean() ? "ja" : "nein";
            case FACTOR -> format.format(Math.round(value.asDouble() * 100)) + " Prozent";
            case CHOICE -> d.options.get(value.asInt());
            case INTEGER, DECIMAL -> format.format(value.asDouble());
        };
    }

    List<Setting> of(Page page) {
        return DEFINITIONS.stream().filter(d -> d.page == page).map(d -> new Setting(d.group, d.key, d.label, d.kind,
                d.min, d.max, settings.get(d.key), settings.standard(d.key), d.options)).toList();
    }

    /** @return Werte vor der Änderung, nur die tatsächlich geänderten */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<String, JsonNode> save(Page page, Map<String, JsonNode> values) {
        settings.forget();
        Map<String, JsonNode> before = new TreeMap<>();
        values.forEach((key, value) -> {
            Definition d = DEFINITIONS.stream().filter(x -> x.page == page && x.key.equals(key)).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("Unbekannte Einstellung: " + key));
            check(d, value);
            JsonNode old = settings.get(key);
            boolean same = d.kind == Kind.BOOLEAN ? old.asBoolean() == value.asBoolean()
                    : old.asDouble() == value.asDouble();
            if (!same) {
                before.put(key, old);
            }
        });
        before.keySet().forEach(key -> settings.set(key, values.get(key)));
        if (settings.getDouble("map.south") >= settings.getDouble("map.north")
                || settings.getDouble("map.west") >= settings.getDouble("map.east")) {
            throw ApiException.badRequest("Die Kartengrenzen umschließen kein Gebiet.");
        }
        if (!before.isEmpty()) {
            events.publishEvent(new WorldChanged());
        }
        if (before.keySet().stream().anyMatch(k -> k.startsWith(Organization.SETTING))) {
            catalog.reload();
            events.publishEvent(new CatalogChanged());
        }
        return before;
    }

    private static void check(Definition d, JsonNode value) {
        boolean valid = value != null && switch (d.kind) {
            case BOOLEAN -> value.isBoolean();
            case INTEGER, CHOICE -> value.isIntegralNumber() && value.canConvertToLong();
            case DECIMAL, FACTOR -> value.isNumber();
        };
        if (!valid || d.kind != Kind.BOOLEAN && (value.asDouble() < d.min || value.asDouble() > d.max)) {
            throw ApiException.badRequest("„" + d.label + "“ liegt außerhalb des erlaubten Bereichs.");
        }
    }
}
