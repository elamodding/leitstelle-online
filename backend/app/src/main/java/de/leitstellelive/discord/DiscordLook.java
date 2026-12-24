package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordSettings.Look;
import de.leitstellelive.discord.DiscordSettings.Options;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.function.Consumer;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Icon;
import net.dv8tion.jda.api.entities.SelfUser;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;

/** Erscheinungsbild und allgemeine Einstellungen des Servers und des Bots. Was Discord nicht erlaubt, steht mit Grund im Ablauf. */
final class DiscordLook {

    /** Direkter Aufruf für das, was die Bibliothek nicht kann. */
    interface Patch {
        void send(String path, Map<String, ?> body);
    }

    private final Patch patch;

    DiscordLook(Patch patch) {
        this.patch = patch;
    }

    static byte[] image(String name) {
        try (InputStream in = DiscordLook.class.getResourceAsStream("/discord/" + name + ".png")) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @param afk Sprachkanal für Abwesende, {@code null} ohne */
    void apply(Guild guild, Options options, VoiceChannel afk, Consumer<String> log) {
        Look look = options.look();
        if (!look.on()) {
            return;
        }
        if (guild.getSelfMember().hasPermission(Permission.MANAGE_SERVER)) {
            server(guild, look, afk, log);
        } else {
            log.accept("Name, Bild und Einstellungen des Servers bleiben, wie sie sind. Dem Bot fehlt das Recht „Server verwalten“, "
                    + "lade ihn über den Einladungslink noch einmal ein");
        }
        bot(guild, look, log);
    }

    private void server(Guild guild, Look look, VoiceChannel afk, Consumer<String> log) {
        if (look.icon()) {
            attempt("Bild des Servers", log, () -> guild.getManager().setIcon(Icon.from(image("icon"), Icon.IconType.PNG)).complete());
        }
        attempt("Sicherheitsstufe, Benachrichtigungen und Bilderfilter", log, () -> guild.getManager()
                .setVerificationLevel(Guild.VerificationLevel.valueOf(look.verification()))
                .setDefaultNotificationLevel(Guild.NotificationLevel.valueOf(look.notifications()))
                .setExplicitContentLevel(Guild.ExplicitContentLevel.valueOf(look.filter())).complete());
        if (afk != null) {
            attempt("Kanal für Abwesende", log, () -> guild.getManager().setAfkChannel(afk)
                    .setAfkTimeout(Guild.Timeout.fromKey(look.afkMinutes() * 60)).complete());
        }
        if (!look.description().isBlank()) {
            if (guild.getFeatures().contains("COMMUNITY")) {
                attempt("Beschreibung des Servers", log,
                        () -> patch.send("/guilds/" + guild.getId(), Map.of("description", look.description())));
            } else {
                log.accept("Die Beschreibung bleibt aus. Discord zeigt sie nur bei Servern, auf denen die Community-Funktion an ist");
            }
        }
        if (look.banner()) {
            image(guild, "BANNER", "Banner", "Boost-Stufe 2", log, () -> guild.getManager().setBanner(Icon.from(image("server"), Icon.IconType.PNG)).complete());
            image(guild, "INVITE_SPLASH", "Bild hinter der Einladung", "Boost-Stufe 1", log,
                    () -> guild.getManager().setSplash(Icon.from(image("server"), Icon.IconType.PNG)).complete());
        }
        // Zuletzt, denn die Bibliothek schickt bei jeder anderen Änderung den Namen mit, den sie gerade kennt.
        if (!look.name().isBlank() && !look.name().equals(guild.getName())) {
            attempt("Name des Servers", log, () -> guild.getManager().setName(look.name()).complete());
        }
    }

    private static void image(Guild guild, String feature, String what, String need, Consumer<String> log, Runnable change) {
        if (guild.getFeatures().contains(feature)) {
            attempt(what, log, change);
        } else {
            log.accept(what + " fehlt noch, Discord erlaubt das erst ab " + need);
        }
    }

    private static void bot(Guild guild, Look look, Consumer<String> log) {
        SelfUser self = guild.getJDA().getSelfUser();
        if (!look.botName().isBlank() && !look.botName().equals(guild.getSelfMember().getEffectiveName())) {
            attempt("Name des Bots", log, () -> guild.getSelfMember().modifyNickname(look.botName()).complete());
        }
        // Ein eigenes Bild bleibt. Neue Bilder nimmt Discord nur selten an.
        if (look.icon() && self.getAvatarId() == null) {
            attempt("Bild des Bots", log, () -> self.getManager().setAvatar(Icon.from(image("icon"), Icon.IconType.PNG)).complete());
        }
        if (!look.botText().isBlank()) {
            attempt("Profil des Bots", log,
                    () -> guild.getJDA().getApplicationManager().setDescription(look.botText()).complete());
        }
    }

    private static void attempt(String what, Consumer<String> log, Runnable change) {
        try {
            change.run();
            log.accept(what + " gesetzt");
        } catch (ErrorResponseException e) {
            log.accept(what + " bleibt unverändert, Discord antwortet: " + e.getMeaning());
        } catch (ApiException | IllegalStateException | IllegalArgumentException | net.dv8tion.jda.api.exceptions.PermissionException e) {
            log.accept(what + " bleibt unverändert: " + e.getMessage());
        }
    }
}
