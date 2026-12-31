package de.leitstellelive.forum;

import de.leitstellelive.chat.ChatService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.Verified;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Wer das Forum sehen, darin schreiben und es betreuen darf. */
@Service
public class ForumAccess {

    /**
     * @param open         das Forum ist geöffnet, sonst sieht es nur das Team
     * @param guests       auch ohne Anmeldung lesbar, nur dann nehmen Suchmaschinen es auf
     * @param discord      Abgleich mit Discord
     * @param discordNames wer auf Discord kein Spielkonto verknüpft hat, erscheint mit seinem Namen von dort
     */
    public record Options(boolean open, boolean guests, boolean discord, boolean discordNames) {
    }

    private final GameSettings settings;
    private final JdbcClient db;
    private final ChatService chat;

    ForumAccess(GameSettings settings, JdbcClient db, ChatService chat) {
        this.settings = settings;
        this.db = db;
        this.chat = chat;
    }

    public Options options() {
        return new Options(settings.getBoolean("forum.open"), settings.getBoolean("forum.guests"), settings.getBoolean("forum.discord"),
                settings.getBoolean("forum.discordNames"));
    }

    @Transactional
    public void save(Options options) {
        if (options.discord && !settings.getBoolean("forum.discord")) {
            db.sql("UPDATE forum_boards SET discord_resumed = true").update();
        }
        Map.of("forum.open", options.open, "forum.guests", options.guests, "forum.discord", options.discord, "forum.discordNames", options.discordNames)
                .forEach(settings::set);
    }

    /** Ob jemand fremde Beiträge ändern und löschen darf. Dafür zählt dasselbe wie im Admin-Bereich: das Recht für Meldungen und der zweite Faktor. */
    boolean moderates(SessionUser user) {
        return mayModerate(user) && Verified.here();
    }

    boolean mayModerate(SessionUser user) {
        return user != null && user.owner() == null && (user.role() == Role.OWNER || user.role().isStaff()
                && db.sql("SELECT EXISTS (SELECT 1 FROM role_permissions WHERE role = :role AND permission = 'MODERATION_REPORTS')")
                .param("role", user.role().name()).query(Boolean.class).single());
    }

    /** Beiträge von Teammitgliedern mit gleichem oder höherem Rang ändert nur der Owner. */
    void requireRankOver(SessionUser user, Long author) {
        if (user.role() == Role.OWNER || author == null || author == user.id()) {
            return;
        }
        Role role = db.sql("SELECT role FROM users WHERE id = :id").param("id", author).query(Role.class).single();
        if (role.isStaff() && role.ordinal() >= user.role().ordinal()) {
            throw ApiException.forbidden("Das darf bei diesem Teammitglied nur der Owner.");
        }
    }

    void requireRead(SessionUser user) {
        Options now = options();
        if (!now.open && (user == null || !user.role().isStaff())) {
            throw ApiException.forbidden("Das Forum ist zurzeit geschlossen.");
        }
        if (!now.guests && user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Bitte melde dich an, um das Forum zu lesen.");
        }
    }

    /** @param moderates Ergebnis von {@link #moderates}, das Team ist von den Grenzen für neue Konten ausgenommen */
    void requireWrite(SessionUser user, boolean moderates) {
        requireRead(user);
        if (user.owner() != null) {
            throw ApiException.forbidden("Aus einer temporären Sitzung heraus kannst du nicht im Forum schreiben.");
        }
        chat.requireNotMuted(user.id());
        long hours = settings.getLong("forum.minAgeHours");
        if (!moderates && hours > 0 && db.sql("SELECT created_at > now() - make_interval(hours => :hours) FROM users WHERE id = :id")
                .param("hours", (int) hours).param("id", user.id()).query(Boolean.class).single()) {
            throw ApiException.forbidden("Neue Konten können erst nach " + (hours == 1 ? "einer Stunde" : hours + " Stunden") + " im Forum schreiben.");
        }
    }

    long postsPerHour() {
        return settings.getLong("forum.postsPerHour");
    }

    long topicsPerDay() {
        return settings.getLong("forum.topicsPerDay");
    }

    /** So lange lässt sich ein eigener Beitrag ändern, {@code null} ohne Grenze. */
    Duration editTime() {
        long hours = settings.getLong("forum.editHours");
        return hours == 0 ? null : Duration.ofHours(hours);
    }
}
