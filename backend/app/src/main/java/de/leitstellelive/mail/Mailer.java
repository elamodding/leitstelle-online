package de.leitstellelive.mail;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.mail.MailSettings.Config;
import de.leitstellelive.mail.MailSettings.Security;
import de.leitstellelive.users.ResetChannel;
import de.leitstellelive.users.SiteAddress;
import jakarta.mail.MessagingException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Properties;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/** Verschickt E-Mails über den eingerichteten Postausgang. */
@Component
public class Mailer implements ResetChannel {

    private static final Logger LOG = LoggerFactory.getLogger(Mailer.class);
    private static final String NAME = "Leitstelle-Live";
    private static final String TIMEOUT_MS = "10000";
    /** Beim Newsletter wartet niemand. Käme die Bestätigung zu spät, ginge dieselbe E-Mail noch einmal hinaus. */
    private static final String PATIENT_MS = "120000";

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private final MailSettings settings;
    private final GameSettings game;
    private final SiteAddress site;

    Mailer(MailSettings settings, GameSettings game, SiteAddress site) {
        this.settings = settings;
        this.game = game;
        this.site = site;
    }

    @Override
    public String key() {
        return "MAIL";
    }

    @Override
    public boolean available() {
        return settings.current().isPresent();
    }

    @Override
    public void send(Message message) {
        if (message.email() == null) {
            return;
        }
        settings.current().ifPresent(config -> send(config, message.email(),
                Letter.newPassword(message.name(), message.code(), message.minutes()), false));
    }

    /** Für viele Empfänger: Der Aufrufer entscheidet, was nach einem Fehler passiert. */
    public void deliver(String to, Bulletin bulletin) throws MailException {
        Config config = settings.current().orElseThrow(() -> new MailSendException("Kein Mailserver eingerichtet"));
        String url = site.known().orElse(null);
        boolean christmas = christmas();
        send(config, to, bulletin.subject(), LetterDesign.text(bulletin, url, christmas), LetterDesign.html(bulletin, url, christmas), bulletin.oneClick(), PATIENT_MS);
    }

    /** Liegt es am Mailserver oder den Zugangsdaten, scheitert jede weitere Nachricht genauso. */
    public static boolean unreachable(MailException e) {
        // Erreicht Spring den Server nicht, steht die Ursache an der Ausnahme selbst, sonst nur bei der einzelnen Nachricht.
        return !(e instanceof MailPreparationException) && (!(e instanceof MailSendException failed) || failed.getCause() != null || failed.getFailedMessages().isEmpty());
    }

    /** Hat der Mailserver diese Nachricht nur vorläufig abgelehnt (Antwort 4xx), etwa weil gerade zu viele hinausgehen? */
    public static boolean temporary(MailException e) {
        if (!(e instanceof MailSendException failed)) {
            return false;
        }
        for (Exception cause : failed.getMessageExceptions()) {
            for (Exception x = cause; x instanceof MessagingException m; x = m.getNextException()) {
                int code = x instanceof SMTPSendFailedException s ? s.getReturnCode() : x instanceof SMTPAddressFailedException a ? a.getReturnCode() : 0;
                if (code >= 400 && code < 500) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Schickt eine Nachricht. Geht das nicht, steht der Grund nur im Protokoll, denn ändern kann ihn nur das Team. */
    public void deliver(String to, Letter letter) {
        Config config = settings.current().orElseThrow(() -> ApiException.conflict("Das Spiel kann zurzeit keine E-Mails verschicken."));
        try {
            send(config, to, letter, letter.seasonal() && christmas());
        } catch (MailException e) {
            LOG.warn("E-Mail nicht verschickt: {}", explain(e));
            throw ApiException.conflict("Die E-Mail ließ sich nicht verschicken. Prüfe die Adresse oder versuche es später noch einmal.");
        }
    }

    private boolean christmas() {
        return game.getBoolean("mail.christmas") && Season.christmas(LocalDate.now(ZONE), game.getLong("mail.christmasExtraDays"));
    }

    /**
     * Schickt eine Probenachricht und nennt die Ursache, wenn das nicht geht.
     *
     * @param christmas Gestaltung, {@code null} für die, die heute gilt
     */
    public void test(String to, Boolean christmas) {
        Config config = settings.current().orElseThrow(() -> ApiException.conflict("Richte den Mailserver zuerst ein."));
        try {
            send(config, MailSettings.checkAddress(to), Letter.sample(), christmas == null ? christmas() : christmas);
        } catch (MailException e) {
            throw ApiException.conflict(explain(e));
        }
    }

    private void send(Config config, String to, Letter letter, boolean christmas) {
        String url = site.known().orElse(null);
        send(config, to, letter.subject(), LetterDesign.text(letter, url, christmas), LetterDesign.html(letter, url, christmas), null, TIMEOUT_MS);
    }

    /** @param oneClick Adresse zum Abmelden mit einem Klick aus dem Mailprogramm, {@code null} ohne */
    private static void send(Config config, String to, String subject, String text, String html, String oneClick, String timeout) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(config.host());
        sender.setPort(config.port());
        Properties options = sender.getJavaMailProperties();
        if (!config.username().isEmpty()) {
            sender.setUsername(config.username());
            sender.setPassword(config.password());
            options.put("mail.smtp.auth", "true");
        }
        options.put("mail.smtp.ssl.enable", String.valueOf(config.security() == Security.TLS));
        options.put("mail.smtp.starttls.enable", String.valueOf(config.security() == Security.STARTTLS));
        options.put("mail.smtp.starttls.required", String.valueOf(config.security() == Security.STARTTLS));
        options.put("mail.smtp.ssl.checkserveridentity", "true");
        options.put("mail.smtp.connectiontimeout", TIMEOUT_MS);
        options.put("mail.smtp.timeout", timeout);
        options.put("mail.smtp.writetimeout", TIMEOUT_MS);
        var message = sender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_RELATED, StandardCharsets.UTF_8.name());
            helper.setFrom(config.sender(), NAME);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, html);
            if (oneClick != null) {
                message.setHeader("List-Unsubscribe", "<" + oneClick + ">");
                message.setHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
            }
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailPreparationException("Nachricht nicht aufgebaut", e);
        }
        try {
            sender.send(message);
        } catch (MailSendException e) {
            // Ohne gescheiterte Nachricht ist sie angekommen, nur das Trennen der Verbindung ging schief.
            if (e.getCause() == null || !e.getFailedMessages().isEmpty()) {
                throw e;
            }
        }
    }

    /** Ursache in Worten, ohne Zugangsdaten. */
    public static String explain(MailException e) {
        if (e instanceof MailAuthenticationException) {
            return "Der Mailserver lehnt Benutzername oder Passwort ab. Manche Anbieter verlangen ein eigenes App-Passwort.";
        }
        if (!unreachable(e)) {
            return "Der Mailserver nimmt die Nachricht nicht an. Stimmt die Absenderadresse?";
        }
        return "Der Mailserver ist so nicht erreichbar. Prüfe Adresse, Port und Verschlüsselung.";
    }
}
