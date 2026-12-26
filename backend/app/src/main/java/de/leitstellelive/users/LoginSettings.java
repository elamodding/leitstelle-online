package de.leitstellelive.users;

import de.leitstellelive.core.ShortCache;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Anbieter, über die sich Spieler anmelden können. */
@Component
public class LoginSettings {

    public record Config(boolean discord, boolean google, String googleId, String googleSecret) {
        @Override
        public String toString() {
            return "Config[" + discord + ", " + google + ", " + googleId + "]";
        }
    }

    private static final Config NONE = new Config(true, true, "", "");

    private final JdbcClient db;
    private final ShortCache<Config> cache = new ShortCache<>(this::load);

    LoginSettings(JdbcClient db) {
        this.db = db;
    }

    public Config current() {
        return cache.get();
    }

    private Config load() {
        return db.sql("SELECT discord, google, google_id, google_secret FROM login_settings").query(Config.class).optional().orElse(NONE);
    }

    public void save(Config config) {
        db.sql("INSERT INTO login_settings (discord, google, google_id, google_secret) VALUES (:discord, :google, :googleId, :googleSecret) "
                        + "ON CONFLICT (id) DO UPDATE SET discord = excluded.discord, google = excluded.google, google_id = excluded.google_id, "
                        + "google_secret = excluded.google_secret").paramSource(config).update();
        cache.forget();
    }
}
