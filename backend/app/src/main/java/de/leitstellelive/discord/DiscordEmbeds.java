package de.leitstellelive.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.SelfUser;

/** Einheitliches Aussehen aller Nachrichten des Bots. */
final class DiscordEmbeds {

    static final int GOOD = 0x43A047;
    static final int CLOSED = 0x757575;
    static final int OPEN = 0xE53935;
    static final int BUSY = 0xF9A825;

    private DiscordEmbeds() {
    }

    static EmbedBuilder of(SelfUser bot, int color) {
        return new EmbedBuilder().setColor(color).setFooter("Leitstelle-Live", bot.getEffectiveAvatarUrl());
    }

    /** Eine erste Zeile wie {@code # Titel} oder {@code **Titel**} wird zur Überschrift. */
    static EmbedBuilder text(SelfUser bot, int color, String text) {
        String[] parts = text.strip().split("\\R", 2);
        String title = parts[0].startsWith("# ") ? parts[0].substring(2).strip()
                : parts[0].matches("\\*\\*[^*]+\\*\\*") ? parts[0].substring(2, parts[0].length() - 2).strip() : "";
        if (title.isEmpty() || title.length() > 256) {
            return of(bot, color).setDescription(text.strip());
        }
        return of(bot, color).setTitle(title).setDescription(parts.length < 2 || parts[1].isBlank() ? null : parts[1].strip());
    }
}
