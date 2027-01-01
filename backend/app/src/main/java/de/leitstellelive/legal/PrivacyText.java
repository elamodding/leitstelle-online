package de.leitstellelive.legal;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.deck.DeckDevices;
import de.leitstellelive.devices.DeviceData;
import de.leitstellelive.discord.DiscordSettings;
import de.leitstellelive.donations.PayPal;
import de.leitstellelive.legal.LegalPages.Draft;
import de.leitstellelive.legal.LegalPages.Imprint;
import de.leitstellelive.mail.Mailer;
import de.leitstellelive.recruiting.AiSettings;
import de.leitstellelive.speech.SpeechSettings;
import de.leitstellelive.system.Archive;
import de.leitstellelive.team.TeamApplications;
import de.leitstellelive.users.IdentityProvider;
import de.leitstellelive.users.LoginSettings;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Schreibt die Datenschutzerklärung aus dem, was das Spiel wirklich speichert und welche Dienste gerade eingeschaltet sind. Kommt eine Funktion dazu, die
 * persönliche Daten verarbeitet, gehört sie hier hinein.
 */
@Component
class PrivacyText {

    /** Was gerade eingeschaltet ist. Davon hängen die Abschnitte ab. */
    record Services(boolean mail, boolean google, boolean discord, boolean discordLogin, String ai, boolean speech, boolean youtube, boolean forum, boolean donations, boolean paypal, boolean devices) {

        /** Für die Anzeige im Admin-Bereich. */
        List<String> names() {
            List<String> names = new ArrayList<>();
            add(names, mail, "E-Mail-Versand und Newsletter");
            add(names, google, "Anmelden mit Google");
            add(names, discord, "Discord");
            add(names, ai != null, "KI (" + ai + ")");
            add(names, speech, "Stimmen von ElevenLabs");
            add(names, youtube, "Videos von YouTube");
            add(names, forum, "Forum");
            add(names, donations, "Spendenseite");
            add(names, paypal, "Spenden mit PayPal");
            add(names, devices, "Technische Daten der Geräte");
            return names;
        }

        private static void add(List<String> names, boolean on, String name) {
            if (on) {
                names.add(name);
            }
        }
    }

    private final GameSettings settings;
    private final Mailer mailer;
    private final DiscordSettings discord;
    private final AiSettings ai;
    private final SpeechSettings speech;
    private final List<IdentityProvider> providers;
    private final LoginSettings login;
    private final PayPal paypal;
    private final DeviceData devices;
    private final JdbcClient db;

    PrivacyText(GameSettings settings, Mailer mailer, DiscordSettings discord, AiSettings ai, SpeechSettings speech, List<IdentityProvider> providers, LoginSettings login, PayPal paypal, DeviceData devices,
                JdbcClient db) {
        this.db = db;
        this.settings = settings;
        this.mailer = mailer;
        this.discord = discord;
        this.ai = ai;
        this.speech = speech;
        this.providers = providers;
        this.login = login;
        this.paypal = paypal;
        this.devices = devices;
    }

    /** Auch wenn das Spiel nicht mehr fragt, sind frühere Zustimmungen noch gespeichert. */
    private boolean consents() {
        return settings.getBoolean("discord.restore")
                || db.sql("SELECT EXISTS (SELECT 1 FROM discord_links WHERE refresh_token IS NOT NULL)").query(Boolean.class).single();
    }

    Services services() {
        // Ob der Bot gerade verbunden ist, zählt hier nicht. Sonst fehlte der Abschnitt nach jedem Neustart für kurze Zeit.
        boolean bot = discord.connected();
        return new Services(mailer.available(), providers.stream().anyMatch(p -> p.key().equals("GOOGLE") && p.ready()), bot, bot && discord.hasSecret() && login.current().discord(),
                ai.current().active() ? provider(ai.current().url()) : null, speech.current().active(),
                settings.getBoolean("feature.playerVideos") && settings.getBoolean("feature.youtubeVideos"), settings.getBoolean("forum.open"), settings.getBoolean("donation.open"), settings.getBoolean("donation.open") && paypal.ready(), devices.inUse());
    }

    private static String provider(String url) {
        if (url.contains("groq.com")) {
            return "Groq";
        }
        if (url.contains("mistral.ai")) {
            return "Mistral AI";
        }
        if (url.contains("googleapis.com")) {
            return "Google";
        }
        try {
            String host = URI.create(url).getHost();
            return host == null ? "eigener Server" : host.matches("127\\..*|localhost") ? "eigener Server" : host;
        } catch (IllegalArgumentException e) {
            return "eigener Server";
        }
    }

    /** Der ganze Text zum Entwurf, mit einfachen Formatierungen. */
    String of(Draft draft) {
        return draft.privacy().own() ? draft.privacy().text() : automatic(draft);
    }

    String automatic(Draft draft) {
        Services on = services();
        Imprint who = draft.imprint();
        StringBuilder text = new StringBuilder();
        part(text, "Wer verantwortlich ist", "Verantwortlich für die Verarbeitung deiner Daten ist " + given(oneLine(who.name() + "\n" + who.address())) + ", E-Mail: " + given(who.email())
                + (who.contact().isEmpty() ? "." : ". Weiterer Kontakt: " + oneLine(who.contact()) + "."));
        part(text, "Das Wichtigste vorweg", """
                - Hier gibt es keine Werbung, kein Werbetracking und keine Statistikdienste anderer Firmen. Wir verkaufen keine Daten
                - Zum Spielen brauchst du kein echtes Profil. Dein Spielername darf erfunden sein
                - Karten, Schriften und Bilder kommen von unserem eigenen Server. Die Anbieter der Kartendaten erfahren deine IP-Adresse nicht
                - Eine Nachricht genügt, und wir geben dir Auskunft oder löschen dein Konto""");
        part(text, "Server und Protokolle", "Das Spiel und seine Websites laufen auf einem Server bei: " + given(oneLine(draft.privacy().host())) + "\n\n"
                + """
                Rufst du eine Seite auf, verarbeitet der Server deine IP-Adresse, den Zeitpunkt, die aufgerufene Adresse, die Seite, von der du kommst, und die Kennung deines Browsers. Ohne diese Angaben kann er nicht antworten. Er hält sie in Protokollen fest, damit wir Fehler und Angriffe erkennen. Die Zugriffsprotokolle löscht er in der Regel nach 14 Tagen, technische Protokolle des Spiels weichen neueren, sobald ihr Speicherplatz voll ist.

                Jeden Tag entsteht eine Sicherung aller Daten. Sie wird in der Regel nach 14 Tagen gelöscht. Bis dahin kann sie auch Daten enthalten, die im Spiel schon gelöscht sind.

                Rechtsgrundlage ist Art. 6 Abs. 1 Buchst. f DSGVO. Unser berechtigtes Interesse ist ein sicherer und stabiler Betrieb.""");
        part(text, "Cookies und Speicher im Browser", """
                Wir setzen nur Cookies, ohne die es nicht geht. Deshalb fragen wir nicht um Erlaubnis (§ 25 Abs. 2 Nr. 2 TDDDG).

                - **LLSESSION** hält dich angemeldet, bis zu 14 Tage
                - **XSRF-TOKEN** schützt dich davor, dass eine fremde Seite in deinem Namen etwas auslöst
                - **LLDEVICE** merkt sich ein Gerät, nur für Mitglieder des Teams

                Außerdem merkt sich das Spiel Einstellungen in deinem Browser, zum Beispiel Lautstärke, Kartenansicht und angefangene Texte. Sie bleiben dort, bis du die Daten dieser Seite im Browser löschst.""");
        part(text, "Dein Spielkonto", """
                Für dein Konto speichern wir Spielernamen, E-Mail-Adresse, Zeitpunkt der Registrierung und des letzten Besuchs, deine Einstellungen und deinen Spielstand. Dein Passwort speichern wir nur verschlüsselt als Prüfwert, lesen können wir es nicht. Hast du dich mit einem Creator-Code registriert, speichern wir auch ihn.

                Zu jedem Tag halten wir fest, wie viele Minuten du verbunden warst, höchstens 800 Tage lang. Daran sehen wir, wie das Spiel genutzt wird.

                Andere Spieler sehen deinen Spielernamen, deinen Rang, dein Profil, deine Wachen und deine Statistik. In den Einstellungen kannst du ausblenden, dass du online bist. Deine E-Mail-Adresse sieht nur das Team.

                Rechtsgrundlage ist Art. 6 Abs. 1 Buchst. b DSGVO, denn ohne diese Daten kannst du nicht spielen. Für die Spielzeit gilt Art. 6 Abs. 1 Buchst. f DSGVO.""");
        part(text, "Schutz vor Missbrauch", """
                Bei Registrierung, Anmeldung und fehlgeschlagenen Versuchen speichern wir IP-Adresse, Browserkennung und Zeitpunkt für 90 Tage. Damit erkennen wir fremde Zugriffe und mehrere Konten derselben Person. Verstößt jemand gegen die Regeln, speichern wir Verwarnungen und Sperren samt Grund, bei gesperrten IP-Adressen auch diese.

                Was das Team im Admin-Bereich ändert, steht in einem Protokoll, damit es nachvollziehbar bleibt. Es kann auch deinen Spielernamen und geänderte Angaben deines Kontos enthalten. Löschen wir dein Konto, entfernen wir die Angaben dort. Die Nummer deines Kontos und Begründungen, die das Team geschrieben hat, bleiben stehen.

                Rechtsgrundlage ist Art. 6 Abs. 1 Buchst. f DSGVO. Unser berechtigtes Interesse ist ein faires und sicheres Spiel.""");
        if (on.devices) {
            part(text, "Technische Daten deiner Geräte", """
                    Wir fragen dich im Spiel, ob wir technische Daten deiner Geräte speichern dürfen. Damit sehen wir, auf welchen Geräten das Spiel ruckelt, und können es dort schneller machen. Das ist freiwillig. Lehnst du ab, spielst du ohne Nachteile weiter, und wir speichern nichts davon. Unser Team kann dich später noch einmal fragen, zum Beispiel wenn das Spiel bei dir ruckelt. Auch dann darfst du ablehnen.

                    Erlaubst du es, liest das Spiel auf jedem Gerät, auf dem du dich anmeldest, was der Browser verrät: Art des Geräts, Betriebssystem, Browser und seine Version, Name der Grafikkarte, Zahl der Prozessorkerne, ungefährer Arbeitsspeicher, Größe und Anzeigefaktor des Bildschirms. Dazu kommen die eingestellte Grafik, die gemessenen Bilder je Sekunde und wann du zuletzt auf dem Gerät gespielt hast. Damit ein Gerät nicht mehrfach zählt, legt das Spiel eine zufällige Nummer im Speicher deines Browsers ab und speichert sie auch bei uns.

                    Die Daten gehören zu deinem Konto, damit du sie ansehen und löschen kannst. Unser Team sieht sie im Admin-Bereich auf der Seite deines Kontos, zusammen mit deinem Spielernamen. So können wir dir auch helfen, wenn das Spiel bei dir ruckelt. In den Statistiken stehen nur Zahlen über alle Geräte zusammen, ohne Namen. An andere geben wir sie nicht weiter. Ein Gerät, auf dem du nicht mehr spielst, löschen wir nach %d Tagen.

                    Deine Erlaubnis nimmst du jederzeit in den Einstellungen unter „Konto“ zurück. Dann löschen wir die Daten sofort. Bist du jünger als 16, frag vorher deine Eltern.

                    Rechtsgrundlage ist deine Einwilligung nach Art. 6 Abs. 1 Buchst. a DSGVO und § 25 Abs. 1 TDDDG.""".formatted(DeviceData.KEEP_DAYS));
        }
        if (settings.getBoolean("feature.streamDeck")) {
            part(text, "Stream Deck", """
                    Verbindest du ein Stream Deck mit dem Spiel, speichern wir den Namen des Computers oder den Namen, den du dem Gerät gibst, die Prüfsumme seines Schlüssels, wann du es verbunden und wann du es zuletzt benutzt hast. So kannst du deine Geräte ansehen und wieder trennen. Trennst du ein Gerät, löschen wir das sofort, sonst nach %d Tagen ohne Nutzung.

                    Rechtsgrundlage ist Art. 6 Abs. 1 Buchst. b DSGVO.""".formatted(DeckDevices.UNUSED_DAYS));
        }
        long images = settings.getLong("tickets.imageDays");
        part(text, "Chat, Tickets und eigene Inhalte", """
                - **Chat:** Nachrichten löschen wir nach 30 Tagen. Gemeldete bleiben, bis die Meldung bearbeitet ist, und danach noch 30 Tage. Das Team kann Nachrichten lesen, wenn es Meldungen bearbeitet
                - **Tickets:** Wir speichern, was du uns schreibst, solange dein Konto besteht. Auf deinen Wunsch gehen Angaben zu deinem Gerät mit, etwa Browser, Fenstergröße, Sprache und Zeitzone, und, wenn du ein Ruckeln gemessen hast, das Ergebnis und wie viele Fahrzeuge, Wachen und Einsätze du hast. %s
                - **Bewerbungen für das Team:** Bewirbst du dich, speichern wir den Posten, deine Antworten und unsere Notizen dazu. Lesen können das nur Teammitglieder, die über Bewerbungen entscheiden. Solange wir nicht entschieden haben, ziehst du sie im Spiel zurück, dann ist sie sofort gelöscht. Sonst löschen wir sie %d Tage nach der Entscheidung, ohne Entscheidung ebenso lange nach dem Absenden, spätestens mit deinem Konto. Im Protokoll des Teams bleibt nur, dass und wie wir entschieden haben, ohne Posten und Antworten
                - **Eigene Inhalte:** Hochgeladene Bilder, Töne und Videos, selbst gebaute Einsätze und Notizen speichern wir, bis du sie oder dein Konto löschst. Was du für andere freigibst, können andere sehen und benutzen
                - **Umfragen:** Beantwortest du eine Frage im Spiel, speichern wir die Antwort mit deinem Konto, damit wir nachfragen können%s

                Rechtsgrundlage ist Art. 6 Abs. 1 Buchst. b DSGVO, bei Umfragen deine Einwilligung nach Art. 6 Abs. 1 Buchst. a DSGVO.""".formatted(images == 0
                ? "Bilder bleiben, solange das Ticket besteht" : "Bilder löschen wir " + images + (images == 1 ? " Tag" : " Tage") + " nach dem Erledigen", TeamApplications.KEEP_DAYS,
                on.discord && discord.options().feedback() ? ". Das Team liest sie mit deinem Spielernamen in einem internen Kanal auf unserem Server bei Discord. Dort bleibt sie auch nach dem Löschen deines Kontos, bis du uns bittest, sie zu entfernen" : ""));
        if (on.mail) {
            part(text, "E-Mails und Newsletter", """
                    Wir schicken dir E-Mails, wenn du deine Adresse bestätigst oder ein neues Passwort brauchst. Änderst du deine Adresse, bekommt auch die alte eine Nachricht, damit niemand sie heimlich austauscht. %s

                    Den Newsletter bekommst du nur, wenn du ihn selbst bestellst. Abbestellen geht jederzeit in den Einstellungen oder über den Link in jeder Ausgabe. Bist du jünger als 16, frag vorher deine Eltern.

                    Rechtsgrundlage ist für die E-Mails zum Konto Art. 6 Abs. 1 Buchst. b DSGVO, für den Newsletter deine Einwilligung nach Art. 6 Abs. 1 Buchst. a DSGVO.""".formatted(
                    draft.privacy().mail().isEmpty() ? "Dafür erhält der Dienst, der sie verschickt, deine Adresse und den Inhalt." : "Verschickt werden sie über: " + oneLine(draft.privacy().mail()) + "."));
        }
        if (on.google || on.discordLogin) {
            String names = on.google && on.discordLogin ? "Google oder Discord" : on.google ? "Google" : "Discord";
            part(text, "Anmelden mit " + names, "Du kannst dich mit " + names + " anmelden, musst es aber nicht. Entscheidest du dich dafür, erfährt der Anbieter, dass du unser Spiel nutzt. Wir bekommen von ihm eine Kennung und "
                    + "deinen Namen dort" + (on.google ? ", von Google außerdem deine E-Mail-Adresse" : "") + ". Lösen kannst du die Verbindung in den Einstellungen. Registrierst du dich so und wir bekommen dabei keine bestätigte E-Mail-Adresse, merken wir uns die Kennung auch nach dem Löschen des Kontos, damit es Belohnungen nicht mehrfach gibt.\n\nRechtsgrundlage ist Art. 6 Abs. 1 Buchst. b DSGVO."
                    + (on.google ? " Datenschutzerklärung von Google: https://policies.google.com/privacy" : ""));
        }
        if (on.discord) {
            DiscordSettings.Link link = discord.options().link();
            part(text, "Discord", """
                    Wir betreiben einen Server bei Discord und verbinden ihn mit dem Spiel. Verknüpfst du dein Konto, speichern wir deine Kennung und deinen Namen bei Discord, bis du die Verknüpfung löst%s oder dein Konto gelöscht wird. %s%s Hast du für das Verknüpfen Credits bekommen, behalten wir die Kennung auch danach, damit es sie nicht mehrfach gibt. Auf unserem Server speichert der Bot je Mitglied Kennung, Name, Punkte, Zahl der Nachrichten und Minuten im Gespräch, aber keine Inhalte. Das bleibt gespeichert, bis du uns um die Löschung bittest.%s Antworten im Quiz löschen wir nach 30 Tagen, Tickets ohne Spielkonto 90 Tage nach dem Schließen, Eingriffe der Moderation nach 180 Tagen.

                    Aus dem Spiel gehen unter anderem Spielernamen, Namen und Nachrichten der Verbünde, neue Registrierungen und Tickets an unseren Server bei Discord, je nachdem, was eingeschaltet ist. Das kann auch dich betreffen, wenn du Discord selbst nicht nutzt. E-Mail- und IP-Adressen geben wir nie weiter.

                    Rechtsgrundlage ist Art. 6 Abs. 1 Buchst. b DSGVO, wenn du dein Konto verknüpfst, sonst Art. 6 Abs. 1 Buchst. f DSGVO. Unser berechtigtes Interesse ist der Austausch in der Gemeinschaft. Für alles, was du auf Discord selbst tust, gilt die Datenschutzerklärung von Discord: https://discord.com/privacy""".formatted(settings.getBoolean("discord.unlinkOnLeave") ? ", unseren Server verlässt" : "", !link.on() ? "Neue Verknüpfungen sind zurzeit abgeschaltet."
                    : link.required() ? "Zum Spielen ist die Verknüpfung zurzeit nötig. Ohne sie kommst du nicht ins Spiel, solange die Verbindung zu Discord besteht." : "Die Verknüpfung ist freiwillig.",
                    consents() ? " Verknüpfst du dich, meldest du dich an oder registrierst du dich über die Seite von Discord, fragt Discord dich auch, ob wir dich einem Server hinzufügen dürfen. Das nutzen wir nur, um dich auf unseren eigenen Server zurückzuholen, falls er zerstört wird oder umzieht. Dafür speichern wir einen Schlüssel von Discord und beim Verlassen unseres Servers den Zeitpunkt, bis du die Erlaubnis in den Einstellungen des Spiels oder auf Discord zurückziehst oder die Verknüpfung endet. Mit einem Code verknüpfst du dich ohne diese Erlaubnis. Rechtsgrundlage dafür ist deine Einwilligung nach Art. 6 Abs. 1 Buchst. a DSGVO." : "",
                    discord.options().life().away().on() ? " Hast du dein Konto verknüpft und länger nicht gespielt, erinnert dich der Bot je Pause einmal mit einer Direktnachricht. Wir speichern dafür, wann er dir zuletzt geschrieben hat. Du kannst das jederzeit mit dem Knopf unter der Nachricht oder im Spiel in den Einstellungen abschalten." : ""));
        }
        if (on.forum) {
            boolean guests = settings.getBoolean("forum.guests");
            boolean mirrored = on.discord && settings.getBoolean("forum.discord");
            part(text, "Forum", "Beiträge erscheinen mit deinem Spielernamen. " + (guests ? "Das Forum ist öffentlich, auch Suchmaschinen können es lesen." : "Lesen kann sie nur, wer angemeldet ist.")
                    + (mirrored ? " Beiträge gehen auch an unseren Server bei Discord, und Beiträge von dort erscheinen im Forum." : "")
                    + "\n\nGelöschte Beiträge entfernen wir nach 30 Tagen endgültig. Wird dein Konto gelöscht, bleiben deine Beiträge ohne deinen Namen stehen. Sollen auch sie weg, schreib uns das dazu.\n\n"
                    + "Rechtsgrundlage ist Art. 6 Abs. 1 Buchst. b DSGVO.");
        }
        if (on.ai != null) {
            part(text, "Künstliche Intelligenz", "Einige Texte schreibt eine KI, zum Beispiel Antworten in Gesprächen mit Anrufern im Spiel" + (settings.getBoolean("feature.ticketAi") ? " und erste Antworten auf Tickets" : "")
                    + ". " + (on.ai.equals("eigener Server") ? "Sie läuft auf einem eigenen Server." : "Anbieter ist: " + on.ai + ".")
                    + "\n\nDie KI bekommt den Text, um den es geht, aber nicht deinen Spielernamen, deine E-Mail-Adresse oder deine IP-Adresse. Was du selbst in den Text schreibst, geht mit. Schreib deshalb nichts Persönliches hinein."
                    + (on.discord ? " Stellst du der KI auf Discord eine Frage, speichern wir Frage, Antwort und deinen Namen dort für 90 Tage." : "")
                    + "\n\nRechtsgrundlage ist Art. 6 Abs. 1 Buchst. f DSGVO. Unser berechtigtes Interesse sind lebendige Gespräche und schnelle Hilfe.");
        }
        part(text, "Stimmen", (on.speech ? "Anrufer und Besatzungen sprechen mit Stimmen von ElevenLabs. Dorthin geht der gesprochene Text, zum Beispiel mit der Adresse des erfundenen Einsatzes, aber weder dein Name noch deine IP-Adresse. "
                + "Datenschutzerklärung von ElevenLabs: https://elevenlabs.io/privacy-policy\n\n" : "")
                + "Lässt du dir Texte von deinem Browser vorlesen, kommt es auf die Stimme an. Eine Onlinestimme schickt den Text an den Hersteller deines Browsers. Eine Stimme, die auf deinem Gerät liegt, tut das nicht."
                + (on.speech ? "\n\nRechtsgrundlage ist Art. 6 Abs. 1 Buchst. f DSGVO. Unser berechtigtes Interesse ist ein Spiel, das man hören kann." : ""));
        if (on.youtube) {
            part(text, "Videos von YouTube", """
                    Im Spiel kannst du Videos von YouTube abspielen. Sie laden erst, wenn du es erlaubst. Dann erfährt Google unter anderem deine IP-Adresse und kann Cookies setzen. Die Erlaubnis gilt für dein Gerät, zurücknehmen kannst du sie im selben Fenster.

                    Rechtsgrundlage ist deine Einwilligung nach Art. 6 Abs. 1 Buchst. a DSGVO und § 25 Abs. 1 TDDDG. Datenschutzerklärung von Google: https://policies.google.com/privacy""");
        }
        if (on.donations) {
            part(text, "Spenden", """
                    Spenden sind freiwillig und laufen über den Anbieter, den du auf der Spendenseite wählst. Bezahlt wird dort, es gilt seine Datenschutzerklärung. Das Spiel speichert nicht, wer gespendet hat, und verbindet Spenden nicht mit Spielerkonten. Als Empfänger sehen wir aber die Angaben, die der Anbieter oder die Bank uns zeigt, meist Name, Betrag und Verwendungszweck. Wir bewahren sie so lange auf, wie es das Steuerrecht verlangt.

                    Rechtsgrundlage ist Art. 6 Abs. 1 Buchst. b und c DSGVO.""" + (on.paypal ? """


                    Spendest du mit PayPal, schickt unser Server den Betrag dorthin, und du bestätigst die Zahlung auf der Seite von PayPal. Danach meldet PayPal unserem Server, ob sie angekommen ist. Dabei nennt PayPal auch deinen Namen und deine E-Mail-Adresse, der Server speichert sie nicht. Anbieter ist die PayPal (Europe) S.à r.l. et Cie, S.C.A., Luxemburg. Datenschutzerklärung von PayPal: https://www.paypal.com/de/legalhub/paypal/privacy-full""" : ""));
        }
        String abroad = abroad(on);
        if (!abroad.isEmpty()) {
            part(text, "Daten außerhalb der EU", "Bei diesen Anbietern können Daten in die USA oder andere Länder außerhalb der EU gelangen: " + abroad + ". Grundlage dafür ist der Angemessenheitsbeschluss der EU-Kommission für die USA, "
                    + "soweit der Anbieter danach zertifiziert ist, sonst sind es die Standardvertragsklauseln der EU.");
        }
        long months = settings.getLong("archive.months");
        part(text, "Wie lange wir Daten behalten", (months <= 0 ? "" : "Beendete Einsätze und alte Buchungen löschen wir nach " + Archive.months(months) + " Monaten. Danach bleiben nur Zahlen für deine Statistik und deine Auszeichnungen, "
                + "zum Beispiel wie viele Einsätze du an einem Tag abgeschlossen hast. Was ein Gebäude, ein Fahrzeug oder eine Ausrüstung gekostet hat, bleibt gespeichert, solange es sie gibt.\n\n") + """
                Dein Konto und alles, was dazugehört, bleibt gespeichert, bis du es löschen lässt. Schreib uns dafür ein Ticket im Spiel oder eine E-Mail. Danach sind die Daten nur noch in den Sicherungen, bis auch diese ablaufen. Andere Fristen und was nach dem Löschen bleibt, stehen oben beim jeweiligen Punkt.

                Müssen wir etwas nach dem Gesetz länger aufbewahren, löschen wir es nach Ablauf dieser Frist.""");
        part(text, "Deine Rechte", """
                - **Auskunft:** Du erfährst, was wir über dich gespeichert haben, und bekommst eine Kopie (Art. 15 DSGVO)
                - **Berichtigung und Löschung:** Falsches ändern wir, nicht mehr Nötiges löschen wir (Art. 16 und 17 DSGVO)
                - **Einschränkung:** In bestimmten Fällen dürfen wir deine Daten nur noch speichern (Art. 18 DSGVO)
                - **Mitnehmen:** Du bekommst deine Daten in einem gängigen Format (Art. 20 DSGVO)
                - **Widerspruch:** Stützen wir uns auf ein berechtigtes Interesse, kannst du aus Gründen, die sich aus deiner besonderen Situation ergeben, jederzeit widersprechen (Art. 21 DSGVO)
                - **Einwilligung zurücknehmen:** Das geht jederzeit und gilt ab dann. Was vorher geschah, bleibt rechtmäßig (Art. 7 Abs. 3 DSGVO)

                Für alles genügt eine E-Mail an die Adresse oben. Du kannst dich außerdem bei einer Datenschutzbehörde beschweren, zum Beispiel in dem Bundesland, in dem du wohnst (Art. 77 DSGVO).

                %s Entscheidungen mit rechtlichen Folgen trifft hier kein Computer allein.""".formatted(on.google || on.discordLogin
                ? "Für ein Konto brauchen wir einen Spielernamen und entweder eine E-Mail-Adresse oder eine Anmeldung über einen anderen Anbieter. Ohne diese Angaben kannst du nicht spielen."
                : "E-Mail-Adresse und Spielername brauchen wir für ein Konto. Ohne sie kannst du nicht spielen."));
        if (!draft.privacy().extra().isEmpty()) {
            text.append(draft.privacy().extra()).append('\n');
        }
        return text.toString().strip();
    }

    private static String abroad(Services on) {
        List<String> names = new ArrayList<>();
        if (on.google || on.youtube || "Google".equals(on.ai)) {
            names.add("Google");
        }
        if (on.discord) {
            names.add("Discord");
        }
        if ("Groq".equals(on.ai)) {
            names.add("Groq");
        }
        if (on.speech) {
            names.add("ElevenLabs");
        }
        if (on.paypal) {
            names.add("PayPal");
        }
        return String.join(", ", names);
    }

    private static void part(StringBuilder text, String title, String content) {
        text.append("## ").append(title).append("\n\n").append(content.strip()).append("\n\n");
    }

    /** Nur in der Vorschau, veröffentlichen lässt sich die Seite ohne die Angaben nicht. */
    static String given(String text) {
        return text.isBlank() ? "(noch nicht eingetragen)" : text;
    }

    /** Mehrere Zeilen einer Anschrift hintereinander. */
    private static String oneLine(String lines) {
        return lines.lines().map(String::strip).filter(l -> !l.isEmpty()).map(l -> l.replaceAll(",$", "")).collect(Collectors.joining(", "));
    }
}
