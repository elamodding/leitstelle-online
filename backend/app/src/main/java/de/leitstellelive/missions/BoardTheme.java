package de.leitstellelive.missions;

import de.leitstellelive.missions.MissionRepository.Mission;
import java.util.List;
import java.util.regex.Pattern;

/** Wie die Lagetafel eines Einsatzes aussieht: ihre Abschnitte und die Aufgaben, die dort vorkommen. */
enum BoardTheme {
    MARCH(List.of(
            new Section("Spitze", "An der Spitze stockt es."),
            new Section("Zugmitte", "In der Mitte drängen sich die Leute."),
            new Section("Sperre am Kreisel", "An der Sperre staut sich der Verkehr."),
            new Section("Abschluss", "Am Ende bleiben Gruppen zurück."),
            new Section("Kundgebungsplatz", "Der Platz füllt sich schneller als gedacht.")),
            List.of(PuzzleKind.CORDON, PuzzleKind.TRIAGE, PuzzleKind.CORDON)),
    VENUE(List.of(
            new Section("Haupteingang", "Am Eingang wächst die Schlange."),
            new Section("Bühne", "Vor der Bühne wird es eng."),
            new Section("Besucherbereich", "Im Publikum braucht jemand Hilfe."),
            new Section("Technik und Strom", "Ein Aggregat macht Geräusche."),
            new Section("Zufahrt und Parkplatz", "Die Rettungszufahrt ist zugeparkt.")),
            List.of(PuzzleKind.TRIAGE, PuzzleKind.CORDON, PuzzleKind.PIPES)),
    FIRE(List.of(
            new Section("Abschnitt Nord", "Im Norden flammt es wieder auf."),
            new Section("Abschnitt Süd", "Im Süden greift der Rauch auf das Nachbarhaus über."),
            new Section("Wasserversorgung", "Der Druck in der Leitung fällt."),
            new Section("Patientenablage", "Es kommen weitere Betroffene heraus."),
            new Section("Bereitstellung", "Neue Kräfte treffen ein und brauchen Platz.")),
            List.of(PuzzleKind.PIPES, PuzzleKind.CORDON, PuzzleKind.TRIAGE, PuzzleKind.PIPES)),
    MEDICAL(List.of(
            new Section("Patientenablage", "Weitere Verletzte werden gebracht."),
            new Section("Behandlungsplatz", "Am Behandlungsplatz fehlen Hände."),
            new Section("Rettungsmittelhalteplatz", "Die Rettungswagen stehen sich im Weg."),
            new Section("Betreuung", "Angehörige suchen einen Ansprechpartner."),
            new Section("Zufahrt", "Schaulustige versperren die Zufahrt.")),
            List.of(PuzzleKind.TRIAGE, PuzzleKind.CORDON, PuzzleKind.TRIAGE)),
    TECHNICAL(List.of(
            new Section("Schadenstelle", "An der Schadenstelle gibt etwas nach."),
            new Section("Abstützung", "Die Stützen müssen nachgesetzt werden."),
            new Section("Pumpen und Strom", "Eine Pumpe fällt aus."),
            new Section("Räumung", "Trümmer versperren den Weg."),
            new Section("Materiallager", "Neues Material muss abgeladen werden.")),
            List.of(PuzzleKind.PIPES, PuzzleKind.SEARCH, PuzzleKind.CORDON)),
    WATER(List.of(
            new Section("Westufer", "Am Westufer wurde etwas gesehen."),
            new Section("Ostufer", "Am Ostufer rufen Leute um Hilfe."),
            new Section("Freies Wasser", "Auf dem Wasser wird der Wind stärker."),
            new Section("Steg und Slipanlage", "Am Steg drängen sich die Boote."),
            new Section("Sanitätsstelle", "An der Sanitätsstelle warten Unterkühlte.")),
            List.of(PuzzleKind.SEARCH, PuzzleKind.TRIAGE, PuzzleKind.SEARCH)),
    MOUNTAIN(List.of(
            new Section("Oberer Hang", "Oben löst sich Geröll."),
            new Section("Mittlere Strecke", "Auf der Strecke ist jemand gestürzt."),
            new Section("Waldstück", "Aus dem Wald kommen Rufe."),
            new Section("Talstation", "An der Talstation sammeln sich die Leute."),
            new Section("Landeplatz", "Der Landeplatz muss frei bleiben.")),
            List.of(PuzzleKind.SEARCH, PuzzleKind.TRIAGE, PuzzleKind.SEARCH));

    /** @param reason was passiert ist, wenn hier plötzlich mehr gebraucht wird */
    record Section(String label, String reason) {
    }

    private final List<Section> sections;
    private final List<PuzzleKind> tasks;

    BoardTheme(List<Section> sections, List<PuzzleKind> tasks) {
        this.sections = sections;
        this.tasks = tasks;
    }

    List<Section> sections() {
        return sections;
    }

    /** Die Arten wechseln sich der Reihe nach ab. */
    PuzzleKind task(int number) {
        return tasks.get(number % tasks.size());
    }

    private static final Pattern PARADE = Pattern.compile("(?i)demo|umzug|kundgebung|versammlung|aufzug|marsch|festzug|blockade|protest|radtour|korso|fracht|fanzug");

    static BoardTheme of(Mission mission) {
        return switch (mission.org()) {
            case "police", "federal-police", "customs" -> mission.guard() && !PARADE.matcher(mission.keyword()).find() ? VENUE : MARCH;
            case "ems" -> mission.guard() ? VENUE : MEDICAL;
            case "water", "sea" -> WATER;
            case "mountain" -> MOUNTAIN;
            case "thw", "bundeswehr", "eod", "towing" -> mission.guard() ? VENUE : TECHNICAL;
            default -> mission.guard() ? VENUE : FIRE;
        };
    }
}
