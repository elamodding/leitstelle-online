package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.player;
import static de.leitstellelive.insights.Sheet.slot;
import static de.leitstellelive.insights.Sheet.text;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.chat.ChatService;
import de.leitstellelive.insights.Report.Trend;
import de.leitstellelive.insights.Report.Unit;

/** Chat, eigene Inhalte der Spieler, Missionen, Auszeichnungen, Discord und Newsletter. */
final class CommunitySheet {

    private static final String CHAT = "FROM chat_messages c WHERE " + within("c.created_at");

    private CommunitySheet() {
    }

    static void fill(Sheet s) {
        s.kept(ChatService.KEEP_DAYS, "Chatnachrichten", Trend.GOOD, "SELECT count(*) " + CHAT)
                .kept(ChatService.KEEP_DAYS, "Schreiben im Chat", Trend.GOOD, "SELECT count(DISTINCT c.user_id) " + CHAT)
                .figure("Neue Freundschaften", "SELECT count(*) FROM friendships f WHERE " + within("f.accepted_at"))
                .figure("Verliehene Auszeichnungen", "SELECT count(*) FROM user_medals m WHERE m.revoked_at IS NULL AND " + within("m.earned_at"))
                .figure("Beförderungen", "SELECT count(*) FROM transactions t WHERE t.ref_type = 'rank' AND " + within("t.created_at"))
                .figure("Abgeholte Missionsbelohnungen", "SELECT count(*) FROM transactions t WHERE t.ref_type = 'quest' AND " + within("t.created_at"))
                .figure("Eingelöste Creator-Codes", "SELECT count(*) FROM creator_uses c WHERE " + within("c.created_at"))
                .figure("Fragen an die KI auf Discord", "SELECT count(*) FROM discord_questions q WHERE " + within("q.created_at"))
                .now("Discord verknüpft", Unit.PERCENT, "SELECT 100.0 * count(d.user_id) / nullif(count(*), 0) FROM users u LEFT JOIN discord_links d ON d.user_id = u.id WHERE NOT u.social", null)
                .now("Newsletter abonniert", "SELECT count(*) FROM newsletter_subscribers WHERE active")
                .now("Grafikpacks in der Galerie", "SELECT count(*) FROM graphic_packs WHERE origin_id IS NULL AND state = 'APPROVED'")
                .now("Soundpacks in der Galerie", "SELECT count(*) FROM sound_packs WHERE origin_id IS NULL AND state = 'APPROVED'")
                .now("Eigene Einsätze in der Galerie", "SELECT count(*) FROM own_missions WHERE origin_id IS NULL AND state = 'APPROVED'");
        s.amounts("Chatnachrichten", "Alte Nachrichten löscht der Server von selbst", "SELECT " + slot("c.created_at") + ", count(*) FILTER (WHERE c.alliance_id IS NOT NULL), "
                + "count(*) FILTER (WHERE c.recipient_id IS NOT NULL), count(*) FILTER (WHERE c.alliance_id IS NULL AND c.recipient_id IS NULL) " + CHAT + " GROUP BY 1",
                "Verbund", "privat", "alle anderen");
        s.amounts("Neue Verknüpfungen mit Discord", null, "SELECT " + slot("d.linked_at") + ", count(*) FROM discord_links d WHERE " + within("d.linked_at") + " GROUP BY 1", "Verknüpfungen");
        s.rank("Womit sich Spieler anmelden", null, "SELECT initcap(provider), count(*) FROM external_logins GROUP BY 1 UNION ALL "
                + "SELECT 'nur E-Mail und Passwort', count(*) FROM users u WHERE NOT u.social AND NOT EXISTS (SELECT 1 FROM external_logins e WHERE e.user_id = u.id) ORDER BY 2 DESC");
        s.table("Creator-Codes", null, "SELECT c.code, u.id, u.name, count(x.user_id), count(x.user_id) FILTER (WHERE " + within("x.created_at") + "), "
                        + "count(p.id) FILTER (WHERE p.last_seen > now() - interval '7 days') FROM creator_codes c LEFT JOIN users u ON u.id = c.user_id LEFT JOIN creator_uses x ON x.code_id = c.id "
                        + "LEFT JOIN users p ON p.id = x.user_id GROUP BY c.id, u.id ORDER BY 4 DESC",
                text("Code"), player("Creator"), column("Eingelöst", Unit.NUMBER), column("Im Zeitraum", Unit.NUMBER), column("Davon aktiv, 7 Tage", Unit.NUMBER));
        s.table("Beliebte Grafikpacks", null, "SELECT p.name, u.id, u.name, (SELECT count(*) FROM graphic_packs k WHERE k.origin_id = p.id) + (SELECT count(*) FROM graphic_adoptions a WHERE a.pack_id = p.id) "
                + "FROM graphic_packs p JOIN users u ON u.id = p.user_id WHERE p.state = 'APPROVED' ORDER BY 4 DESC LIMIT 25", text("Pack"), player("Von"), column("Übernommen", Unit.NUMBER));
        s.table("Meiste Auszeichnungen", null, "SELECT u.id, u.name, count(*), count(*) FILTER (WHERE " + within("m.earned_at") + ") FROM user_medals m JOIN users u ON u.id = m.user_id "
                + "WHERE m.revoked_at IS NULL AND NOT u.social GROUP BY u.id ORDER BY 3 DESC LIMIT 25", player("Spieler"), column("Auszeichnungen", Unit.NUMBER), column("Neu im Zeitraum", Unit.NUMBER));
    }
}
