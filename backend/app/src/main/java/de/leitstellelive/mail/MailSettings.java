package de.leitstellelive.mail;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.ShortCache;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Postausgang des Servers. Das Passwort verlässt das Backend nur in Richtung des Mailservers. */
@Component
public class MailSettings {

    public enum Security { TLS, STARTTLS, NONE }

    /** @param username leer für einen Mailserver ohne Anmeldung */
    public record Config(String host, int port, Security security, String username, String password, String sender) {

        /** Ohne Passwort, damit es nie in ein Protokoll gerät. */
        @Override
        public String toString() {
            return "Config[" + host + ":" + port + ", " + security + ", " + username + ", " + sender + "]";
        }
    }

    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9]([A-Za-z0-9.-]{0,250}[A-Za-z0-9])?");
    private static final Pattern ADDRESS = Pattern.compile("[^\\s@<>\"\\p{Cntrl}]{1,64}@[A-Za-z0-9.-]{1,190}");

    private final JdbcClient db;
    private final ShortCache<Optional<Config>> cache = new ShortCache<>(this::load);

    MailSettings(JdbcClient db) {
        this.db = db;
    }

    public Optional<Config> current() {
        return cache.get();
    }

    private Optional<Config> load() {
        return db.sql("SELECT * FROM mail_settings").query((rs, i) -> new Config(rs.getString("host"), rs.getInt("port"),
                Security.valueOf(rs.getString("security")), rs.getString("username"), rs.getString("password"),
                rs.getString("sender"))).optional();
    }

    public static String checkAddress(String text) {
        if (text == null || !ADDRESS.matcher(text.strip()).matches()) {
            throw ApiException.badRequest("Die E-Mail-Adresse ist ungültig.");
        }
        return text.strip();
    }

    public void save(Config config) {
        if (!HOST.matcher(config.host).matches() || config.port < 1 || config.port > 65_535) {
            throw ApiException.badRequest("Die Adresse des Mailservers ist ungültig.");
        }
        if (config.security == Security.NONE && !config.username.isEmpty()) {
            throw ApiException.badRequest("Ohne Verschlüsselung ginge dein Passwort offen durchs Netz. Wähle TLS oder STARTTLS.");
        }
        if (config.username.length() > 200 || config.password.length() > 500) {
            throw ApiException.badRequest("Die Zugangsdaten sind zu lang.");
        }
        db.sql("INSERT INTO mail_settings (host, port, security, username, password, sender) VALUES (:host, :port, :security, "
                        + ":username, :password, :sender) ON CONFLICT (id) DO UPDATE SET host = excluded.host, port = excluded.port, "
                        + "security = excluded.security, username = excluded.username, password = excluded.password, "
                        + "sender = excluded.sender, updated_at = now()")
                .param("host", config.host).param("port", config.port).param("security", config.security.name())
                .param("username", config.username).param("password", config.password)
                .param("sender", checkAddress(config.sender)).update();
        cache.forget();
    }

    public void off() {
        db.sql("DELETE FROM mail_settings").update();
        cache.forget();
    }
}
