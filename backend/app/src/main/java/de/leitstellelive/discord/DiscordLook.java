package de.leitstellelive.discord;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordSettings.Look;
import de.leitstellelive.discord.DiscordSettings.Options;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
    interface Wire {
        /** @param body {@code null} ohne */
        JsonNode call(String method, String path, Map<String, ?> body);
    }

    private final Wire wire;

    DiscordLook(Wire wire) {
        this.wire = wire;
    }

    static byte[] image(String name) {
        return bytes(name + ".png");
    }

    /** @param file Pfad unter {@code discord/} */
    static byte[] bytes(String file) {
        try (InputStream in = DiscordLook.class.getResourceAsStream("/discord/" + file)) {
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
            log.accept(describe(guild, look));
        }
        if (!look.traits().stream().allMatch(String::isBlank)) {
            log.accept(traits(guild, look, true));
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

    /** Füllt beim Abgleich nur, was noch leer ist. Was das Team in Discord selbst eingetragen hat, bleibt. */
    List<String> fill(Guild guild, Look look) {
        List<String> notes = new ArrayList<>();
        if (!look.on()) {
            return notes;
        }
        if (!guild.getSelfMember().hasPermission(Permission.MANAGE_SERVER)) {
            notes.add("Dem Bot fehlt das Recht „Server verwalten“, lade ihn über den Einladungslink noch einmal ein");
            return notes;
        }
        if (!look.description().isBlank() && (guild.getDescription() == null || guild.getDescription().isBlank())) {
            notes.add(describe(guild, look));
        }
        if (!look.traits().stream().allMatch(String::isBlank)) {
            notes.add(traits(guild, look, false));
        }
        if (look.banner() && guild.getFeatures().contains("BANNER") && guild.getBannerId() == null) {
            attempt("Banner", notes::add, () -> guild.getManager().setBanner(Icon.from(image("server"), Icon.IconType.PNG)).complete());
        }
        if (look.banner() && guild.getFeatures().contains("INVITE_SPLASH") && guild.getSplashId() == null) {
            attempt("Bild hinter der Einladung", notes::add, () -> guild.getManager().setSplash(Icon.from(image("server"), Icon.IconType.PNG)).complete());
        }
        return notes;
    }

    private String describe(Guild guild, Look look) {
        try {
            JsonNode answer = wire.call("PATCH", "/guilds/" + guild.getId(), Map.of("description", look.description()));
            // Manche Felder nimmt Discord an, ohne sie zu übernehmen.
            return answer.isObject() && !answer.path("description").asText().equals(look.description())
                    ? "Die Beschreibung hat Discord nicht übernommen. Schalte in den Servereinstellungen die Community-Funktion ein oder trage sie dort selbst ein"
                    : "Beschreibung des Servers gesetzt";
        } catch (ApiException e) {
            return "Beschreibung des Servers bleibt unverändert: " + e.getMessage();
        }
    }

    /**
     * Eigenschaften im Serverprofil. Discord beschreibt diesen Weg für Bots nicht, deshalb zählt nur, was danach wirklich dort steht.
     *
     * @param replace auch vorhandene ersetzen
     */
    private String traits(Guild guild, Look look, boolean replace) {
        String path = "/guilds/" + guild.getId() + "/profile";
        List<Map<String, Object>> wanted = new ArrayList<>();
        for (String line : look.traits().stream().filter(l -> !l.isBlank()).toList()) {
            String[] parts = line.strip().split("\\s+", 2);
            Map<String, Object> trait = new HashMap<>();
            trait.put("emoji_id", null);
            trait.put("emoji_name", parts[0]);
            trait.put("emoji_animated", false);
            trait.put("label", parts[1]);
            trait.put("position", wanted.size());
            wanted.add(trait);
        }
        try {
            List<String> now = labels(wire.call("GET", path, null));
            List<String> labels = wanted.stream().map(t -> (String) t.get("label")).toList();
            if (now.equals(labels)) {
                return "Eigenschaften des Servers stehen schon da";
            }
            if (!now.isEmpty() && !replace) {
                return "Auf dem Server stehen andere Eigenschaften, sie bleiben. „Gestaltung und Rechte anwenden“ ersetzt sie durch die hier eingetragenen";
            }
            wire.call("PATCH", path, Map.of("traits", wanted));
            if (labels(wire.call("GET", path, null)).equals(labels)) {
                return "Eigenschaften des Servers gesetzt";
            }
        } catch (ApiException e) {
            return BY_HAND + " (" + e.getMessage() + ")";
        }
        return BY_HAND;
    }

    private static List<String> labels(JsonNode profile) {
        List<String> result = new ArrayList<>();
        profile.path("traits").forEach(t -> result.add(t.path("label").asText()));
        return result;
    }

    private static final String BY_HAND = "Eigenschaften lässt Discord den Bot nicht eintragen. Trage sie in den Servereinstellungen unter „Serverprofil“ von Hand ein";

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
