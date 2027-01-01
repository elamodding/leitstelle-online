package de.leitstellelive.discord;

import de.leitstellelive.discord.DiscordSettings.Pick;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;

/**
 * Rollen mit genau einem Recht, zum Beispiel „Bannen“. Das Team vergibt sie in Discord von Hand, der Bot gibt sie niemandem. Was alle
 * ohnehin dürfen, hat keine eigene Rolle. {@link DiscordRanks} legt sie an.
 */
public final class DiscordGrants {

    static final String PREFIX = "right:";
    static final String HEAD = "sep:rights";

    /** Die mächtigsten zuerst: Wer „Rollen verwalten“ hat, kann nur Rollen vergeben, die darunter stehen. */
    private static final Map<String, Permission> ALL = new LinkedHashMap<>();
    private static final Map<String, Pick> LOOKS = new LinkedHashMap<>();

    static {
        add(Permission.ADMINISTRATOR, "🔑 Alle Rechte");
        add(Permission.MANAGE_SERVER, "⚙️ Server verwalten");
        add(Permission.MANAGE_ROLES, "🎭 Rollen verwalten");
        add(Permission.MANAGE_CHANNEL, "📁 Kanäle verwalten");
        add(Permission.MANAGE_WEBHOOKS, "🪝 Webhooks verwalten");
        add(Permission.BAN_MEMBERS, "🔨 Bannen");
        add(Permission.KICK_MEMBERS, "👢 Kicken");
        add(Permission.MODERATE_MEMBERS, "🔇 Muten");
        add(Permission.VIEW_AUDIT_LOGS, "📜 Server-Protokoll lesen");
        add(Permission.VIEW_GUILD_INSIGHTS, "📊 Server-Statistiken sehen");
        add(Permission.MESSAGE_MANAGE, "🧹 Nachrichten löschen");
        add(Permission.PIN_MESSAGES, "📌 Nachrichten anpinnen");
        add(Permission.MESSAGE_MENTION_EVERYONE, "📣 Alle erwähnen");
        add(Permission.BYPASS_SLOWMODE, "⏩ Langsam-Modus umgehen");
        add(Permission.MANAGE_THREADS, "🧵 Threads verwalten");
        add(Permission.CREATE_PRIVATE_THREADS, "🔒 Private Threads eröffnen");
        add(Permission.NICKNAME_MANAGE, "✏️ Nicknamen ändern");
        add(Permission.VOICE_MUTE_OTHERS, "🎙️ Im Sprachkanal muten");
        add(Permission.VOICE_DEAF_OTHERS, "🎧 Im Sprachkanal taub schalten");
        add(Permission.VOICE_MOVE_OTHERS, "🔀 Im Sprachkanal verschieben");
        add(Permission.PRIORITY_SPEAKER, "📢 Vorrang beim Sprechen");
        add(Permission.VOICE_SET_STATUS, "💬 Status im Sprachkanal setzen");
        add(Permission.MANAGE_EVENTS, "📅 Veranstaltungen verwalten");
        add(Permission.CREATE_SCHEDULED_EVENTS, "📆 Veranstaltungen erstellen");
        add(Permission.MANAGE_GUILD_EXPRESSIONS, "😀 Emojis und Sticker verwalten");
        add(Permission.CREATE_GUILD_EXPRESSIONS, "🎨 Emojis und Sticker hinzufügen");
        add(Permission.MESSAGE_SEND_POLLS, "📋 Umfragen starten");
        add(Permission.MESSAGE_EXT_STICKER, "🏷️ Sticker anderer Server");
        add(Permission.MESSAGE_ATTACH_VOICE_MESSAGE, "🎤 Sprachnachrichten senden");
        add(Permission.MESSAGE_TTS, "📖 Nachrichten vorlesen lassen");
        add(Permission.VOICE_USE_SOUNDBOARD, "🎵 Soundboard nutzen");
        add(Permission.VOICE_USE_EXTERNAL_SOUNDS, "🔊 Sounds anderer Server");
        add(Permission.USE_EMBEDDED_ACTIVITIES, "🎮 Aktivitäten starten");
        add(Permission.USE_EXTERNAL_APPLICATIONS, "🧩 Eigene Apps nutzen");
    }

    private DiscordGrants() {
    }

    private static void add(Permission permission, String name) {
        ALL.put(PREFIX + permission.name(), permission);
        LOOKS.put(PREFIX + permission.name(), new Pick(name, 0));
    }

    /**
     * Findet die Rolle wieder, wenn der Bot nach einem Hard-Reset nichts mehr weiß. Nur mit demselben Namen und genau diesem Recht: Ihre
     * Träger gewinnen dadurch nichts dazu.
     */
    static Role find(Guild guild, String key) {
        return guild.getRolesByName(LOOKS.get(key).name(), false).stream().filter(r -> !r.isManaged()
                && r.getPermissionsRaw() == ALL.get(key).getRawValue() && guild.getSelfMember().canInteract(r)).findFirst().orElse(null);
    }

    /** Schlüssel und Recht, in der Reihenfolge auf Discord. */
    static Map<String, Permission> all() {
        return Collections.unmodifiableMap(ALL);
    }

    static Pick look(String key) {
        return LOOKS.get(key);
    }

    public static List<String> names() {
        return LOOKS.values().stream().map(Pick::name).toList();
    }
}
