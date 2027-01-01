package de.leitstellelive.discord;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.dv8tion.jda.api.Permission;

/**
 * Rechte, die das Team im Admin-Bereich vergeben kann. „Administrator“ und das Verwalten von Rollen, Kanälen und Server fehlen mit
 * Absicht: Wer sie bekommt, könnte sich alles andere selbst nehmen.
 * Dafür gibt es {@link DiscordGrants}, Rollen, die jemand mit Absicht von Hand vergibt.
 */
public final class DiscordRights {

    /** @param team nur für Rollen des Teams, nie für alle */
    public record Right(String key, String label, boolean team) {
    }

    private static final Map<Permission, Right> ALL = new LinkedHashMap<>();

    static {
        everyone(Permission.VIEW_CHANNEL, "Kanäle sehen");
        everyone(Permission.MESSAGE_SEND, "Nachrichten schreiben");
        everyone(Permission.MESSAGE_HISTORY, "Ältere Nachrichten lesen");
        everyone(Permission.MESSAGE_ATTACH_FILES, "Dateien und Bilder senden");
        everyone(Permission.MESSAGE_EMBED_LINKS, "Vorschau zu Links");
        everyone(Permission.MESSAGE_ADD_REACTION, "Mit Emojis reagieren");
        everyone(Permission.MESSAGE_EXT_EMOJI, "Emojis anderer Server");
        everyone(Permission.MESSAGE_SEND_POLLS, "Umfragen starten");
        everyone(Permission.CREATE_PUBLIC_THREADS, "Threads eröffnen");
        everyone(Permission.MESSAGE_SEND_IN_THREADS, "In Threads schreiben");
        everyone(Permission.USE_APPLICATION_COMMANDS, "Befehle von Bots nutzen");
        everyone(Permission.CREATE_INSTANT_INVITE, "Andere einladen");
        everyone(Permission.NICKNAME_CHANGE, "Eigenen Nicknamen ändern");
        everyone(Permission.VOICE_CONNECT, "Sprachkanäle betreten");
        everyone(Permission.VOICE_SPEAK, "Sprechen");
        everyone(Permission.VOICE_USE_VAD, "Sprechen ohne Taste");
        everyone(Permission.VOICE_STREAM, "Bildschirm und Video teilen");
        everyone(Permission.VOICE_USE_SOUNDBOARD, "Soundboard");
        team(Permission.MESSAGE_MANAGE, "Fremde Nachrichten löschen");
        team(Permission.MANAGE_THREADS, "Threads verwalten");
        team(Permission.MESSAGE_MENTION_EVERYONE, "Alle erwähnen");
        team(Permission.NICKNAME_MANAGE, "Fremde Nicknamen ändern");
        team(Permission.MODERATE_MEMBERS, "Mitglieder stummschalten");
        team(Permission.KICK_MEMBERS, "Mitglieder entfernen");
        team(Permission.BAN_MEMBERS, "Mitglieder sperren");
        team(Permission.VOICE_MUTE_OTHERS, "Im Sprachkanal stummschalten");
        team(Permission.VOICE_DEAF_OTHERS, "Im Sprachkanal taub schalten");
        team(Permission.VOICE_MOVE_OTHERS, "In andere Sprachkanäle verschieben");
        team(Permission.MANAGE_EVENTS, "Veranstaltungen verwalten");
        team(Permission.VIEW_AUDIT_LOGS, "Protokoll des Servers lesen");
    }

    private DiscordRights() {
    }

    private static void everyone(Permission permission, String label) {
        ALL.put(permission, new Right(permission.name(), label, false));
    }

    private static void team(Permission permission, String label) {
        ALL.put(permission, new Right(permission.name(), label, true));
    }

    public static List<Right> all() {
        return new ArrayList<>(ALL.values());
    }

    static Set<Permission> permissions() {
        return EnumSet.copyOf(ALL.keySet());
    }

    /** @return {@code false}, wenn der Name unbekannt ist oder das Recht nur dem Team zusteht */
    static boolean allowed(String key, boolean team) {
        return ALL.values().stream().anyMatch(r -> r.key.equals(key) && (team || !r.team));
    }

    static Set<Permission> of(Collection<String> keys) {
        Set<Permission> result = EnumSet.noneOf(Permission.class);
        ALL.forEach((permission, right) -> {
            if (keys.contains(right.key)) {
                result.add(permission);
            }
        });
        return result;
    }

    static String label(Permission permission) {
        Right right = ALL.get(permission);
        return right == null ? permission.getName() : right.label;
    }
}
