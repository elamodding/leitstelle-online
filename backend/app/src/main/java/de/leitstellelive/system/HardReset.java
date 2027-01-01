package de.leitstellelive.system;

import de.leitstellelive.medals.MedalService;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.rewards.RewardService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.recruiting.AiSettings;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.staff.ShiftService;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Löscht ausgewählte Teile des Spielstands endgültig. Läuft nur als Kommandozeilenwerkzeug bei angehaltenem Spiel:
 * {@code --hard-reset --parts=missions,buildings}. Das Backup davor erstellt {@code leitstelle-live reset}.
 *
 * <p>Straßendaten, Adressen und die Rechte der Rollen gehören nicht zum Spielstand und bleiben.
 */
@Component
public class HardReset implements ApplicationRunner {

    /** Reihenfolge = Reihenfolge beim Löschen. Jeder Teil nimmt mit, was ohne ihn nicht bestehen kann. */
    public enum Part {
        MISSIONS("Einsätze, Funk und Statistik"),
        BUILDINGS("Gebäude, Fahrzeuge und Personal", MISSIONS),
        ALLIANCES("Verbände mit Kassen, Gebäuden und Chat", MISSIONS),
        CREDITS("Kontostände, zurück auf das Startkapital"),
        CHATS("Chats und Postfächer"),
        SUPPORT("Tickets, Bewerbungen, Meldungen, Verwarnungen, Neuigkeiten, Ankündigungen und Pop-ups"),
        FORUM("Themen und Beiträge im Forum, die Bereiche bleiben"),
        WIKI("Texte des Teams im Wiki"),
        GRAPHICS("Grafikpacks, Bilder, Videos, Gestaltung der Wachen, Soundpacks und eigene Einsätze der Spieler"),
        PLAYERS("Konten aller Spieler", MISSIONS, ALLIANCES),
        TEAM("Konten des Teams, auch dein eigenes", MISSIONS, ALLIANCES),
        CONTENT("Eigene Inhalte: Vorlagen, Fahrzeuge, Gebäudetypen, Lehrgänge, Symbole", MISSIONS, BUILDINGS),
        SETTINGS("Einstellungen, Spendenseite, Events, gesperrte Adressen und die Zugänge zu KI, Stimmen, Discord, PayPal und Mailserver. Impressum und Datenschutzerklärung bleiben"),
        LOGS("Protokolle, Anmeldungen, Verlauf der Kennzahlen und technische Daten der Geräte");

        private final String label;
        private final List<Part> includes;

        Part(String label, Part... includes) {
            this.label = label;
            this.includes = List.of(includes);
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Choice(String key, String label, List<String> includes) {
    }

    private final JdbcClient db;
    private final GameSettings settings;
    private final AiSettings ai;
    private final RankService ranks;
    private final RewardService rewards;
    private final PersonnelService personnel;
    private final ShiftService shifts;
    private final MedalService medals;

    HardReset(JdbcClient db, GameSettings settings, AiSettings ai, RankService ranks, RewardService rewards,
              PersonnelService personnel, ShiftService shifts, MedalService medals) {
        this.db = db;
        this.settings = settings;
        this.ai = ai;
        this.ranks = ranks;
        this.rewards = rewards;
        this.personnel = personnel;
        this.shifts = shifts;
        this.medals = medals;
    }

    public static List<Choice> choices() {
        return List.of(Part.values()).stream().map(p -> new Choice(p.key(), p.label,
                p.includes.stream().map(Part::key).toList())).toList();
    }

    /** Prüft die Auswahl und ergänzt, was mit ihr verschwinden muss. */
    public static Set<Part> parse(Collection<String> keys) {
        Set<Part> parts = EnumSet.noneOf(Part.class);
        for (String key : keys) {
            Part part = List.of(Part.values()).stream().filter(p -> p.key().equals(key)).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("Diesen Teil des Spielstands gibt es nicht."));
            parts.add(part);
            parts.addAll(part.includes);
        }
        if (parts.isEmpty()) {
            throw ApiException.badRequest("Wähle aus, was gelöscht werden soll.");
        }
        return parts;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!args.containsOption("hard-reset")) {
            return;
        }
        Set<Part> parts = parse(args.containsOption("parts")
                ? List.of(args.getOptionValues("parts").get(0).split(",")) : List.of());
        reset(parts);
        parts.forEach(p -> System.out.println("Gelöscht: " + p.label));
    }

    /** Alles oder nichts, in einer Transaktion. */
    @Transactional
    public void reset(Set<Part> parts) {
        long startCredits = settings.getLong("economy.startCredits");
        clear("users WHERE session_owner_id IS NOT NULL");
        for (Part part : parts) {
            switch (part) {
                case MISSIONS -> {
                    missions();
                    clear("mission_plans", "mission_reliefs", "traffic_events", "patrol_routes", "clinic_trips", "clinic_cases", "clinic_days", "clinics", "clinic_groups");
                    medals.forgetMissions();
                }
                case BUILDINGS -> buildings(startCredits);
                case ALLIANCES -> clear("boosters WHERE alliance_id IS NOT NULL", "chat_messages WHERE alliance_id IS NOT NULL", "alliance_requests", "alliance_events", "alliances");
                case CREDITS -> credits(startCredits);
                case CHATS -> clear("chat_reports", "chat_messages", "inbox_messages");
                case SUPPORT -> clear("team_applications", "tickets", "ticket_images", "profile_reports", "warnings", "announcements", "popups", "news",
                        "newsletters WHERE source LIKE 'news:%'");
                case WIKI -> clear("wiki_articles");
                // Der Bot fände seine Themen auf Discord sonst wieder und holte sie zurück. So legt er neue Kanäle an.
                case FORUM -> {
                    clear("forum_topics", "forum_gone");
                    db.sql("UPDATE forum_boards SET discord_channel = NULL, discord_error = NULL").update();
                    db.sql("DELETE FROM forum_tags WHERE gone").update();
                    db.sql("UPDATE forum_tags SET discord_tag = NULL, discord_emoji = NULL").update();
                    db.sql("UPDATE forum_boards b SET tags_stale = EXISTS (SELECT 1 FROM forum_tags t WHERE t.board_id = b.id)").update();
                }
                case GRAPHICS -> clear("own_missions", "sound_reports", "sound_adoptions", "user_sounds", "sound_packs", "sound_files", "player_videos", "graphic_reports", "building_graphics", "graphic_adoptions", "user_graphics", "graphic_packs",
                        "graphic_images");
                case PLAYERS -> {
                    returnLoans();
                    clear("users WHERE role = 'PLAYER'", "email_bonus_subjects", "creator_claims", "special_rewards WHERE id IN (SELECT reward_id FROM milestones)", "milestones", "discord_link_rewards WHERE user_id IS NULL");
                }
                case TEAM -> {
                    returnLoans();
                    clear("users WHERE role <> 'PLAYER'", "discord_link_rewards WHERE user_id IS NULL");
                }
                case CONTENT -> clear("aao_presets", "global_schools", "mission_templates", "equipment_types", "vehicle_types", "building_types", "trainings",
                        "vehicle_roles", "callsign_schemes", "icons", "content_versions");
                // Inhalte und Einstellungen legt der nächste Start im Auslieferungszustand neu an.
                case SETTINGS -> {
                    // Impressum und Datenschutzerklärung bleiben: Die Website ist auch danach öffentlich.
                    // discord_alliances bleibt: Sonst wüsste der Bot nicht mehr, welche Bereiche er auf Discord wieder löschen muss.
                    clear("events", "newsletters WHERE source IS NULL OR source LIKE 'event:%' OR source LIKE 'update:%'", "ip_blocks", "game_settings WHERE key NOT LIKE 'legal.%'", "mail_settings", "login_settings", "discord_settings", "discord_instagram", "discord_objects", "discord_tickets",
                            "discord_posts", "discord_links", "discord_departures", "discord_restores", "discord_link_codes", "discord_game_tickets", "discord_incidents",
                            "discord_members", "discord_rooms", "discord_quiz_answers", "discord_quiz", "discord_alarms",
                            "discord_tasks", "discord_absences", "discord_questions", "discord_giveaway_entries", "discord_giveaways", "weekly_codes", "creator_plan", "milestone_plan", "quest_plan", "medal_plan", "holiday_plans",
                            "radio_lines", "staff_ranks", "window_videos", "donation_paypal", "speech_settings", "speech_clips", "speech_usage");
                    db.sql("UPDATE newsletter_state SET imprint = ''").update();
                    ranks.restore();
                    rewards.restore();
                    // Abschalten statt löschen, sonst gälte wieder ein alter Schlüssel aus der Serverkonfiguration.
                    ai.off();
                }
                case LOGS -> clear("admin_audit_log", "login_log", "stats_samples", "player_days", "server_samples", "bulk_actions", "device_reports");
            }
        }
        // Erst am Ende, damit der Eintrag auch bleibt, wenn die Protokolle selbst gelöscht wurden.
        db.sql("INSERT INTO admin_audit_log (admin_name, action, target_type, reason) VALUES ('System', 'Hard-Reset ausgeführt', "
                + "'system', :parts)").param("parts", "Gelöscht: " + parts.stream().map(p -> p.label)
                .collect(Collectors.joining("; "))).update();
        settings.forget();
    }

    /** Verliehenes gehört solange dem Entleiher und verschwände sonst mit ihm. Die Fahrzeuge stehen hier schon alle auf ihrer Wache. */
    private void returnLoans() {
        List<Long> lent = db.sql("""
                UPDATE vehicles v SET user_id = l.owner_id, building_id = l.home_id, geom = b.geom, partner_id = NULL, reserve = false, crew = 0, crew_trainings_json = '{}', status = 6,
                    version = v.version + 1 FROM vehicle_loans l JOIN buildings b ON b.id = l.home_id WHERE l.vehicle_id = v.id RETURNING v.id""").query(Long.class).list();
        clear("vehicle_loans", "vehicle_offers");
        if (!lent.isEmpty()) {
            db.sql("UPDATE personnel SET vehicle_id = NULL WHERE vehicle_id IN (:ids)").param("ids", lent).update();
            db.sql("UPDATE equipment SET vehicle_id = NULL WHERE vehicle_id IN (:ids)").param("ids", lent).update();
            lent.stream().sorted().forEach(personnel::crewNew);
        }
    }

    private void missions() {
        clear("archived_days", "archived_keywords", "archived_players", "archived_alliances", "container_errands", "dropped_containers", "deployments", "radio_messages", "radio_talks", "vehicle_queue", "missions", "global_missions_state", "alliance_events", "event_progress", "quest_rounds",
                "jobs WHERE type LIKE 'mission.%' AND type NOT IN ('mission.generate', 'mission.dispatch') OR type LIKE 'person.%' "
                        + "OR type = 'alliance.event' OR type LIKE 'vehicle.%' OR type LIKE 'deployment.%' OR type LIKE 'treatment.%' OR type LIKE 'staging.%' OR type = 'radio.talk'");
        List<Long> borrowed = db.sql("SELECT id FROM vehicles WHERE doctor_aboard OR school_trip OR EXISTS (SELECT 1 FROM restocks r WHERE r.vehicle_id = vehicles.id) ORDER BY id").query(Long.class).list();
        // Fahrzeuge stehen wieder auf ihrer Wache, nicht besetzte bleiben im Status 6.
        db.sql("UPDATE vehicles v SET status = CASE WHEN v.status = 6 AND v.unavailable_until IS NULL "
                + "OR v.out_of_service OR EXISTS (SELECT 1 FROM refits r WHERE r.vehicle_id = v.id) OR v.crew = 0 AND NOT b.volunteer THEN 6 ELSE 2 END, current_mission_id = NULL, post_at = NULL, "
                + "route_json = NULL, unavailable_until = NULL, depart_at = NULL, arrive_at = NULL, geom = b.geom, doctor_due = NULL, doctor_aboard = false, school_trip = false, course_id = NULL, staging_id = NULL, "
                + "version = v.version + 1 FROM buildings b WHERE b.id = v.building_id").update();
        clear("staging_areas", "restocks");
        // Wer im Unterricht sitzt, bleibt bis zum Ende dort und ist danach gleich zurück.
        db.sql("UPDATE personnel SET trip_vehicle_id = NULL WHERE trip_vehicle_id IS NOT NULL").update();
        db.sql("UPDATE buildings SET muster_json = NULL WHERE muster_json IS NOT NULL").update();
        borrowed.forEach(personnel::refresh);
        personnel.settleVolunteers();
        shifts.settle();
    }

    /** Wer danach zu wenig für einen neuen Anfang hätte, bekommt wieder das Startkapital. */
    private void buildings(long startCredits) {
        clear("courses", "buildings", "planned_sites", "jobs WHERE type IN ('mission.generate', 'mission.dispatch', 'building.construction', 'campaign.step', "
                + "'course.finish', 'staff.salary', 'station.duty')");
        // Globale Schulen bleiben und setzen gleich neue Termine an.
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'course.open'").update();
        db.sql("""
                WITH poor AS (UPDATE users u SET credits = :start FROM (SELECT id, credits FROM users) old
                    WHERE old.id = u.id AND u.credits < :start RETURNING u.id, :start - old.credits AS amount)
                INSERT INTO transactions (user_id, amount, balance_after, reason)
                SELECT id, amount, :start, 'Neuanfang' FROM poor""").param("start", startCredits).update();
        db.sql("UPDATE users SET practice_json = NULL, settings_json = coalesce(settings_json, '{}') || '{\"tutorial\": true, \"learning\": true, \"lessons\": []}'").update();
    }

    private void credits(long startCredits) {
        clear("archived_income", "transactions", "alliance_transactions", "bank_credits", "boosters", "daily_rewards", "special_reward_claims", "creator_claims",
                "discord_link_rewards", "weekly_code_uses", "alliance_grants", "alliance_goals");
        db.sql("UPDATE alliance_projects SET paid = 0").update();
        // Diese Credits sind schon weg, beim Abbestellen gibt es nichts mehr zurückzuholen.
        db.sql("UPDATE newsletter_subscribers SET paid = 0").update();
        db.sql("UPDATE refits SET cost = 0").update();
        db.sql("UPDATE alliances SET treasury = 0").update();
        db.sql("UPDATE users SET credits = :start, rank_points = 0, rank_rewarded = 0, practice_json = CASE WHEN practice_json IS NULL THEN NULL ELSE "
                + "jsonb_build_object('credits', :start, 'rankPoints', 0, 'rankRewarded', 0, 'transaction', 0) END").param("start", startCredits).update();
        db.sql("INSERT INTO transactions (user_id, amount, balance_after, reason) "
                + "SELECT id, credits, credits, 'Startkapital' FROM users").update();
    }

    private void clear(String... tables) {
        for (String table : tables) {
            db.sql("DELETE FROM " + table).update();
        }
    }
}
