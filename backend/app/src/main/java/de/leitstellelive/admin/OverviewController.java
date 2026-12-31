package de.leitstellelive.admin;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.graphics.GalleryService;
import de.leitstellelive.missions.OwnMissions;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.sounds.SoundGallery;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.team.TeamApplications;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Was auf das Team wartet, was ansteht, und die Suche über alle Bereiche. Jeder sieht nur, wofür er ein Recht hat. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin")
@Requires(team = true)
class OverviewController {

    enum Level { INFO, WARN, URGENT }

    /**
     * Etwas, das jemand erledigen sollte.
     *
     * @param page  Seite des Admin-Bereichs, {@code entry} der Eintrag oder Reiter darauf
     * @param badge ob die Zahl in der Navigation erscheint
     */
    record Task(String key, String page, String entry, String label, long count, Level level, String note, boolean badge) {
    }

    enum Kind { EVENT, DEPLOYMENT, ALLIANCE_EVENT, UPDATE, MAINTENANCE }

    /** @param until {@code null}, wenn es kein Ende gibt */
    record Date(Kind kind, String title, String note, Instant at, Instant until, String page) {
    }

    /** Menge von heute, verglichen mit gestern bis zur selben Uhrzeit. */
    record Today(String key, String label, long value, Long yesterday) {
    }

    record OnlinePlayer(long id, String name, long rankPoints, String alliance) {
    }

    record Overview(List<Task> tasks, List<Date> dates, List<Today> today, List<OnlinePlayer> online) {
    }

    /** @param kind PLAYER, ALLIANCE, TICKET oder SETTING */
    record Hit(String kind, String page, String entry, String label, String note) {
    }

    private static final int HITS = 8;
    private static final long DISK_WARN = 85;

    private final JdbcClient db;
    private final AdminAccess access;
    private final ModerationService moderation;
    private final GalleryService gallery;
    private final OwnMissions ownMissions;
    private final SoundGallery sounds;
    private final Presence presence;
    private final GameSettings settings;
    private final TeamApplications applications;

    OverviewController(JdbcClient db, AdminAccess access, ModerationService moderation, GalleryService gallery, OwnMissions ownMissions,
                       SoundGallery sounds, Presence presence, GameSettings settings, TeamApplications applications) {
        this.applications = applications;
        this.db = db;
        this.access = access;
        this.moderation = moderation;
        this.gallery = gallery;
        this.ownMissions = ownMissions;
        this.sounds = sounds;
        this.presence = presence;
        this.settings = settings;
    }

    /** Nur die Zahlen für die Navigation, wird oft abgefragt. */
    @GetMapping("/tasks")
    List<Task> tasks(@AuthenticationPrincipal SessionUser admin) {
        return tasks(admin, access.permissions(admin.role()));
    }

    @GetMapping("/overview")
    Overview overview(@AuthenticationPrincipal SessionUser admin) {
        Set<Permission> rights = access.permissions(admin.role());
        return new Overview(tasks(admin, rights), dates(admin, rights), rights.contains(Permission.DASHBOARD) ? today() : List.of(),
                rights.contains(Permission.PLAYERS_VIEW) ? online() : List.of());
    }

    private List<Task> tasks(SessionUser admin, Set<Permission> rights) {
        List<Task> result = new ArrayList<>();
        if (rights.contains(Permission.MODERATION_REPORTS)) {
            add(result, "reports", "moderation", "meldungen", "offene Meldungen", moderation.countOpen(admin.role()), Level.URGENT);
        }
        if (rights.contains(Permission.MODERATION_REVIEW)) {
            List<String> below = ModerationService.below(admin.role());
            add(result, "graphics", "moderation", "grafiken", "Grafikpacks zu prüfen", gallery.countOpen(below), Level.WARN);
            add(result, "sounds", "moderation", "toene", "Soundpacks zu prüfen", sounds.countOpen(below), Level.WARN);
            add(result, "ownMissions", "moderation", "einsaetze", "eigene Einsätze zu prüfen", ownMissions.countOpen(below), Level.WARN);
        }
        if (rights.contains(Permission.APPLICATIONS_DECIDE)) {
            add(result, "applications", "bewerbungen", null, "neue Bewerbungen für das Team", applications.countNew(), Level.WARN);
        }
        if (rights.contains(Permission.TICKETS_ANSWER)) {
            db.sql("""
                            SELECT count(*) FILTER (WHERE state = 'OPEN' AND assignee_id IS NULL) AS free,
                                count(*) FILTER (WHERE assignee_id = :me AND needs_answer) AS mine,
                                count(*) FILTER (WHERE priority = 'URGENT' AND state <> 'WAITING') AS urgent,
                                min(created_at) FILTER (WHERE state = 'OPEN' AND assignee_id IS NULL) AS oldest
                            FROM (SELECT t.*, %s AS needs_answer
                                FROM tickets t WHERE t.state <> 'DONE') t""".formatted(TicketService.NEEDS_ANSWER)).param("me", admin.id()).query(rs -> {
                long free = rs.getLong("free");
                Instant oldest = Sql.instant(rs, "oldest");
                long hours = oldest == null ? 0 : java.time.Duration.between(oldest, Instant.now()).toHours();
                if (free > 0) {
                    result.add(new Task("tickets", "tickets", null, "Tickets ohne Bearbeiter", free, hours >= 24 ? Level.URGENT : Level.WARN,
                            hours < 1 ? null : "das älteste wartet seit " + (hours < 48 ? hours + " Stunden" : hours / 24 + " Tagen"), true));
                }
                add(result, "urgentTickets", "tickets", null, "dringende Tickets", rs.getLong("urgent"), Level.URGENT);
                add(result, "myTickets", "tickets", null, "deiner Tickets warten auf Antwort", rs.getLong("mine"), Level.WARN);
            });
        }
        if (rights.contains(Permission.LIVE_VIEW)) {
            info(result, "deployments", "live", null, "fehlgeschlagene Team-Einsätze der letzten 7 Tage",
                    count("SELECT count(*) FROM deployments WHERE state = 'FAILED' AND run_at > now() - interval '7 days'"), Level.WARN);
        }
        if (rights.contains(Permission.SYSTEM_JOBS)) {
            info(result, "jobs", "system", "warteschlange", "Aufgaben hängen fest",
                    count("SELECT count(*) FROM jobs WHERE run_at < now() - interval '1 minute' AND attempts > 0"), Level.URGENT);
        }
        if (rights.contains(Permission.SYSTEM) && settings.getBoolean("system.maintenance")) {
            result.add(new Task("maintenance", "system", "wartung", "Der Wartungsmodus ist an", 1, Level.URGENT, "nur das Team kann spielen", false));
        }
        if (admin.role() == Role.OWNER) {
            db.sql("SELECT 100 * disk_used / nullif(disk_total, 0) FROM server_samples ORDER BY at DESC LIMIT 1").query(Long.class).optional()
                    .filter(p -> p >= DISK_WARN).ifPresent(p -> result.add(new Task("disk", "server", "auslastung", "Die Festplatte ist zu " + p + " % voll", 1,
                            p >= 95 ? Level.URGENT : Level.WARN, "alte Backups oder Protokolle löschen", false)));
        }
        result.sort(Comparator.comparing(Task::level).reversed());
        return result;
    }

    private static void add(List<Task> tasks, String key, String page, String entry, String label, long count, Level level) {
        if (count > 0) {
            tasks.add(new Task(key, page, entry, label, count, level, null, true));
        }
    }

    private static void info(List<Task> tasks, String key, String page, String entry, String label, long count, Level level) {
        if (count > 0) {
            tasks.add(new Task(key, page, entry, label, count, level, null, false));
        }
    }

    private long count(String sql) {
        return db.sql(sql).query(Long.class).single();
    }

    private List<Date> dates(SessionUser admin, Set<Permission> rights) {
        List<Date> result = new ArrayList<>();
        if (rights.contains(Permission.EVENTS)) {
            result.addAll(db.sql("SELECT name, start_at, end_at FROM events WHERE end_at > now() AND start_at < now() + interval '30 days' ORDER BY start_at LIMIT 10")
                    .query((rs, i) -> new Date(Kind.EVENT, rs.getString(1), "Event", Sql.instant(rs, "start_at"), Sql.instant(rs, "end_at"), "events")).list());
        }
        if (rights.contains(Permission.LIVE_VIEW)) {
            result.addAll(db.sql("SELECT coalesce(request_json ->> 'template', request_json -> 'custom' ->> 'keyword', 'Einsatz') AS title, request_json ->> 'audience' AS audience, run_at "
                            + "FROM deployments WHERE state = 'PLANNED' ORDER BY run_at LIMIT 10")
                    .query((rs, i) -> new Date(Kind.DEPLOYMENT, keyword(rs.getString("title")), "GLOBAL".equals(rs.getString("audience")) ? "globale Großschadenslage" : "geplanter Einsatz",
                            Sql.instant(rs, "run_at"), null, "live")).list());
        }
        if (rights.contains(Permission.ALLIANCES)) {
            result.addAll(db.sql("SELECT e.name, a.name AS alliance, e.started_at, e.ends_at FROM alliance_events e JOIN alliances a ON a.id = e.alliance_id "
                            + "WHERE e.ended_at IS NULL ORDER BY e.ends_at LIMIT 10")
                    .query((rs, i) -> new Date(Kind.ALLIANCE_EVENT, rs.getString("name"), "Verbandsevent von " + rs.getString("alliance"),
                            Sql.instant(rs, "started_at"), Sql.instant(rs, "ends_at"), "verbuende")).list());
        }
        Instant update = settings.getInstant(PlannedUpdate.KEY);
        if (update != null && admin.role() == Role.OWNER) {
            result.add(new Date(Kind.UPDATE, "Update", "installiert die dann neueste Version", update, null, "server"));
        }
        Instant maintenance = settings.getInstant("system.maintenanceAt");
        if (maintenance != null && rights.contains(Permission.SYSTEM) && !settings.getBoolean("system.maintenance")) {
            result.add(new Date(Kind.MAINTENANCE, "Wartung", "danach spielt nur noch das Team", maintenance, null, "system"));
        }
        result.sort(Comparator.comparing(Date::at));
        return result;
    }

    /** Geplant ist der Schlüssel der Vorlage gespeichert, lesbar ist ihr Stichwort. */
    private String keyword(String title) {
        return db.sql("SELECT keyword FROM mission_templates WHERE key = :key").param("key", title).query(String.class).optional().orElse(title);
    }

    private List<Today> today() {
        return List.of(today("registered", "Neue Spieler", "FROM users x WHERE NOT x.social AND x.created_at"),
                today("active", "Aktive Spieler", null),
                today("missions", "Abgeschlossene Einsätze", "FROM missions x WHERE x.state = 'DONE' AND NOT EXISTS (SELECT 1 FROM users s WHERE s.id = x.user_id AND s.social) AND x.finished_at"),
                today("alarms", "Alarmierte Fahrzeuge", "FROM mission_vehicles x WHERE NOT EXISTS (SELECT 1 FROM users s WHERE s.id = x.user_id AND s.social) AND x.alarmed_at"),
                today("chat", "Chatnachrichten", "FROM chat_messages x WHERE x.created_at"),
                today("tickets", "Neue Tickets", "FROM tickets x WHERE x.created_at"));
    }

    private Today today(String key, String label, String from) {
        if (from == null) {
            // Aktive Spieler stehen nur je Tag fest, für „um diese Zeit“ gibt es keinen Vergleich.
            return new Today(key, label, count("SELECT count(*) FROM player_days d JOIN users u ON u.id = d.user_id WHERE NOT u.social AND d.day = (now() AT TIME ZONE 'Europe/Berlin')::date"), null);
        }
        String start = "date_trunc('day', now() AT TIME ZONE 'Europe/Berlin') AT TIME ZONE 'Europe/Berlin'";
        return new Today(key, label, count("SELECT count(*) " + from + " >= " + start),
                count("SELECT count(*) " + from + " >= " + start + " - interval '1 day' AND " + from.substring(from.lastIndexOf(" x.")) + " < now() - interval '1 day'"));
    }

    private List<OnlinePlayer> online() {
        Set<Long> ids = presence.online();
        return ids.isEmpty() ? List.of() : db.sql("SELECT u.id, u.name, u.rank_points, a.name AS alliance FROM users u LEFT JOIN alliance_members m ON m.user_id = u.id "
                        + "LEFT JOIN alliances a ON a.id = m.alliance_id WHERE u.id IN (:ids) AND u.session_owner_id IS NULL ORDER BY lower(u.name) LIMIT 200").param("ids", ids)
                .query((rs, i) -> new OnlinePlayer(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getString(4))).list();
    }

    /** Für das Suchfeld der Navigation. Seiten und Reiter kennt die Oberfläche selbst. */
    @GetMapping("/search")
    List<Hit> search(@AuthenticationPrincipal SessionUser admin, @RequestParam String q) {
        String query = q.trim().toLowerCase();
        List<Hit> result = new ArrayList<>();
        if (query.length() < 2 && !query.matches("\\d")) {
            return result;
        }
        Set<Permission> rights = access.permissions(admin.role());
        List<Hit> values = new ArrayList<>();
        for (SettingsService.Definition d : SettingsService.DEFINITIONS) {
            boolean economy = d.page() == SettingsService.Page.ECONOMY;
            if (rights.contains(economy ? Permission.ECONOMY : Permission.SYSTEM) && (d.group() + " " + d.label()).toLowerCase().contains(query)
                    && values.size() < HITS) {
                values.add(new Hit("SETTING", economy ? "wirtschaft" : "system", "einstellungen/" + d.key(), d.label(), d.group()));
            }
        }
        if (rights.contains(Permission.PLAYERS_VIEW)) {
            result.addAll(hits("PLAYER", "spieler", """
                    SELECT u.id, u.name, coalesce(a.name, 'ohne Verbund') FROM users u LEFT JOIN alliance_members m ON m.user_id = u.id LEFT JOIN alliances a ON a.id = m.alliance_id
                    WHERE u.session_owner_id IS NULL AND (strpos(lower(u.name), :q) > 0 OR strpos(lower(u.email), :q) > 0 OR u.id::text = :q)
                    ORDER BY lower(u.name) <> :q, length(u.name), u.name LIMIT :limit""", query));
        }
        if (rights.contains(Permission.ALLIANCES)) {
            result.addAll(hits("ALLIANCE", "verbuende", "SELECT a.id, a.name, '[' || a.tag || '], ' || (SELECT count(*) FROM alliance_members m WHERE m.alliance_id = a.id) || ' Mitglieder' "
                    + "FROM alliances a WHERE strpos(lower(a.name || ' ' || a.tag), :q) > 0 ORDER BY length(a.name), a.name LIMIT :limit", query));
        }
        if (rights.contains(Permission.TICKETS)) {
            result.addAll(hits("TICKET", "tickets", "SELECT t.id, t.subject, 'Ticket ' || t.id || ' von ' || u.name FROM tickets t JOIN users u ON u.id = t.user_id "
                    + "WHERE strpos(lower(t.subject), :q) > 0 OR t.id::text = :q ORDER BY t.state = 'DONE', t.id DESC LIMIT :limit", query));
        }
        result.addAll(values);
        return result;
    }

    private List<Hit> hits(String kind, String page, String sql, String query) {
        return db.sql(sql).param("q", query).param("limit", HITS)
                .query((rs, i) -> new Hit(kind, page, String.valueOf(rs.getLong(1)), rs.getString(2), rs.getString(3))).list();
    }
}
