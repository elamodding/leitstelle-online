package de.leitstellelive.mail;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.mail.MailSettings.Config;
import de.leitstellelive.mail.MailSettings.Security;
import de.leitstellelive.users.ResetChannel;
import jakarta.mail.MessagingException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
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

    private final MailSettings settings;

    Mailer(MailSettings settings) {
        this.settings = settings;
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
        settings.current().ifPresent(config -> send(config, message.email(), "Dein Code für ein neues Passwort", """
                Hallo %s,

                für dein Konto bei Leitstelle-Live wurde ein neues Passwort angefordert. Dein Code:

                %s

                Gib ihn auf der Anmeldeseite unter „Passwort vergessen?“ ein. Er gilt %d Minuten.

                Warst du das nicht, musst du nichts tun. Dein Passwort bleibt, wie es ist. Gib den Code niemandem weiter, auch nicht dem Team.
                """.formatted(message.name(), message.code(), message.minutes())));
    }

    /** Schickt eine Nachricht. Geht das nicht, steht der Grund nur im Protokoll, denn ändern kann ihn nur das Team. */
    public void deliver(String to, String subject, String text) {
        Config config = settings.current().orElseThrow(() -> ApiException.conflict("Das Spiel kann zurzeit keine E-Mails verschicken."));
        try {
            send(config, to, subject, text);
        } catch (MailException e) {
            LOG.warn("E-Mail nicht verschickt: {}", explain(e));
            throw ApiException.conflict("Die E-Mail ließ sich nicht verschicken. Prüfe die Adresse oder versuche es später noch einmal.");
        }
    }

    /** Schickt eine Probenachricht und nennt die Ursache, wenn das nicht geht. */
    public void test(String to) {
        Config config = settings.current().orElseThrow(() -> ApiException.conflict("Richte den Mailserver zuerst ein."));
        try {
            send(config, MailSettings.checkAddress(to), "Probe vom Spielserver",
                    "Diese E-Mail kommt von deinem Spielserver. Damit können Spieler ihr Passwort selbst zurücksetzen.\n");
        } catch (MailException e) {
            throw ApiException.conflict(explain(e));
        }
    }

    private static void send(Config config, String to, String subject, String text) {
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
        options.put("mail.smtp.timeout", TIMEOUT_MS);
        options.put("mail.smtp.writetimeout", TIMEOUT_MS);
        var message = sender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(config.sender(), NAME);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text);
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailSendException("Nachricht nicht aufgebaut", e);
        }
        sender.send(message);
    }

    /** Ursache in Worten, ohne Zugangsdaten. */
    private static String explain(MailException e) {
        if (e instanceof MailAuthenticationException) {
            return "Der Mailserver lehnt Benutzername oder Passwort ab. Manche Anbieter verlangen ein eigenes App-Passwort.";
        }
        if (e instanceof MailSendException failed && !failed.getFailedMessages().isEmpty()) {
            return "Der Mailserver nimmt die Nachricht nicht an. Stimmt die Absenderadresse?";
        }
        return "Der Mailserver ist so nicht erreichbar. Prüfe Adresse, Port und Verschlüsselung.";
    }
}
