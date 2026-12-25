package de.leitstellelive.discord;

import de.leitstellelive.discord.DiscordLife.Rooms;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.RestAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Eigene Sprachkanäle: Wer den Kanal zum Öffnen betritt, bekommt einen eigenen. Ist der leer, verschwindet er. */
@Component
class DiscordRooms {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordRooms.class);
    private static final Set<Permission> OWN = EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT);

    private static final String BUSY = "Discord nimmt die Änderung gerade nicht an. Versuch es in ein paar Minuten noch einmal.";
    private static final int RENAMES = 2;
    private static final Duration RENAME_WINDOW = Duration.ofMinutes(10);

    private final Map<Long, List<Instant>> renamed = new ConcurrentHashMap<>();
    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordModeration moderation;

    DiscordRooms(JdbcClient db, DiscordSettings settings, DiscordModeration moderation) {
        this.db = db;
        this.settings = settings;
        this.moderation = moderation;
    }

    /** Jemand hat den Sprachkanal gewechselt. Läuft auf dem Arbeitsfaden, damit nie zwei Kanäle für dieselbe Person entstehen. */
    void moved(Guild guild, Member member, AudioChannel left, AudioChannel joined) {
        if (joined != null && settings.object(guild.getIdLong(), DiscordSetup.ROOM_DOOR).orElse(0) == joined.getIdLong() && !member.getUser().isBot()) {
            open(guild, member, joined);
        }
        if (left != null) {
            close(guild, left.getIdLong());
        }
    }

    /** Was sich leerte, während der Bot weg war, oder sich nicht löschen ließ. */
    void sweep(Guild guild) {
        // Ein frischer Kanal gilt noch als leer, bis Discord den Umzug meldet.
        for (long id : db.sql("SELECT channel_id FROM discord_rooms WHERE guild_id = :guild AND created_at < now() - interval '1 minute'")
                .param("guild", guild.getIdLong()).query(Long.class).list()) {
            try {
                close(guild, id);
            } catch (RuntimeException e) {
                LOG.warn("Eigener Sprachkanal nicht aufgeräumt: {}", e.getMessage());
            }
        }
    }

    void gone(long channelId) {
        db.sql("DELETE FROM discord_rooms WHERE channel_id = :id").param("id", channelId).update();
        renamed.remove(channelId);
    }

    private void open(Guild guild, Member member, AudioChannel door) {
        Rooms rules = settings.options().life().rooms();
        // Bis hierher kann die Person schon weitergezogen sein.
        if (!rules.on() || member.getVoiceState() == null || member.getVoiceState().getChannel() == null
                || member.getVoiceState().getChannel().getIdLong() != door.getIdLong()) {
            return;
        }
        Optional<VoiceChannel> own = db.sql("SELECT channel_id FROM discord_rooms WHERE guild_id = :guild AND owner_id = :owner")
                .param("guild", guild.getIdLong()).param("owner", member.getIdLong()).query(Long.class).list().stream()
                .map(guild::getVoiceChannelById).filter(java.util.Objects::nonNull).findFirst();
        if (own.isEmpty() && db.sql("SELECT count(*) FROM discord_rooms WHERE guild_id = :guild").param("guild", guild.getIdLong())
                .query(Long.class).single() >= rules.max()) {
            guild.kickVoiceMember(member).queue(null, e -> LOG.debug("Nicht getrennt: {}", e.getMessage()));
            return;
        }
        VoiceChannel room = own.orElseGet(() -> create(guild, member, rules, door));
        try {
            guild.moveVoiceMember(member, room).complete();
        } catch (RuntimeException e) {
            // Schon wieder weg, dann braucht den Kanal niemand.
            LOG.debug("Nicht umgezogen: {}", e.getMessage());
            close(guild, room.getIdLong());
        }
    }

    private VoiceChannel create(Guild guild, Member member, Rooms rules, AudioChannel door) {
        Category category = door instanceof VoiceChannel v ? v.getParentCategory() : null;
        String name = member.getEffectiveName();
        VoiceChannel room = guild.createVoiceChannel(DiscordTickets.cut(rules.name().replace("{name}", moderation.clean(name) ? name : "Unbekannt"), 100), category)
                .setUserlimit(rules.size()).complete();
        db.sql("INSERT INTO discord_rooms (channel_id, guild_id, owner_id) VALUES (:id, :guild, :owner)").param("id", room.getIdLong())
                .param("guild", guild.getIdLong()).param("owner", member.getIdLong()).update();
        room.sendMessageEmbeds(new EmbedBuilder().setColor(settings.options().rgb()).setTitle("🔊 Dein Funkkreis")
                .setDescription(member.getAsMention() + ", dieser Kanal gehört dir. Sobald alle weg sind, verschwindet er von selbst.").build())
                .addComponents(ActionRow.of(Button.secondary("room:name", "✏️ Umbenennen"), Button.secondary("room:size", "👥 Plätze"),
                        Button.secondary("room:lock", "🔒 Schließen oder öffnen"), Button.secondary("room:take", "👑 Übernehmen")))
                .setAllowedMentions(Set.of()).queue(null, e -> LOG.warn("Knöpfe für den Sprachkanal fehlen: {}", e.getMessage()));
        return room;
    }

    private void close(Guild guild, long id) {
        if (owner(id).isEmpty()) {
            return;
        }
        VoiceChannel room = guild.getVoiceChannelById(id);
        if (room != null && room.getMembers().stream().anyMatch(m -> !m.getUser().isBot())) {
            return;
        }
        if (room != null) {
            try {
                room.delete().reason("Eigener Sprachkanal ist leer").complete();
            } catch (ErrorResponseException e) {
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_CHANNEL) {
                    throw e;
                }
            }
        }
        gone(id);
    }

    private Optional<Long> owner(long channelId) {
        return db.sql("SELECT owner_id FROM discord_rooms WHERE channel_id = :id").param("id", channelId).query(Long.class).optional();
    }

    /** @return warum jemand hier nichts ändern darf */
    Optional<String> refusal(Member member, long channelId) {
        Optional<Long> owner = owner(channelId);
        return owner.isEmpty() ? Optional.of("Diesen Kanal hat der Bot nicht geöffnet.")
                : owner.get() == member.getIdLong() ? Optional.empty() : Optional.of("Das kann nur, wem der Kanal gehört: <@" + owner.get() + ">");
    }

    Modal form(boolean name) {
        TextInput input = name ? TextInput.create("name", TextInputStyle.SHORT).setRequiredRange(1, 60).build()
                : TextInput.create("size", TextInputStyle.SHORT).setRequiredRange(1, 2).build();
        return Modal.create(name ? "room:naming" : "room:sizing", name ? "Kanal umbenennen" : "Plätze festlegen")
                .addComponents(Label.of(name ? "Neuer Name" : "Plätze, 0 für beliebig viele", input)).build();
    }

    String rename(Member member, VoiceChannel room, String name) {
        return refusal(member, room.getIdLong()).orElseGet(() -> {
            if (name.isBlank() || !moderation.clean(name)) {
                return "Dieser Name geht nicht.";
            }
            if (!mayRename(room.getIdLong())) {
                return "Discord erlaubt nur zwei neue Namen in zehn Minuten. Versuch es später noch einmal.";
            }
            return done(room.getManager().setName("🔊 " + name.strip())) ? "Der Kanal heißt jetzt „" + name.strip() + "“." : BUSY;
        });
    }

    String resize(Member member, VoiceChannel room, String size) {
        return refusal(member, room.getIdLong()).orElseGet(() -> {
            if (!size.strip().matches("\\d{1,2}")) {
                return "Gib eine Zahl von 0 bis 99 ein.";
            }
            int limit = Integer.parseInt(size.strip());
            return !done(room.getManager().setUserLimit(limit)) ? BUSY : limit == 0 ? "Der Kanal hat jetzt beliebig viele Plätze." : "Der Kanal hat jetzt " + limit + (limit == 1 ? " Platz." : " Plätze.");
        });
    }

    /** Nach dem zweiten Mal sperrt Discord jede Änderung am Kanal, auch die der Plätze. */
    private boolean mayRename(long channelId) {
        boolean[] free = new boolean[1];
        Instant since = Instant.now().minus(RENAME_WINDOW);
        renamed.compute(channelId, (id, times) -> {
            List<Instant> recent = new ArrayList<>(times == null ? List.of() : times.stream().filter(t -> t.isAfter(since)).toList());
            free[0] = recent.size() < RENAMES;
            if (free[0]) {
                recent.add(Instant.now());
            }
            return recent;
        });
        return free[0];
    }

    /** Wartet höchstens fünf Sekunden. Bei einer Sperre durch Discord hielte die Bibliothek den Faden sonst minutenlang fest. */
    private static boolean done(RestAction<?> action) {
        CompletableFuture<?> running = action.submit();
        try {
            running.get(5, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            LOG.debug("Sprachkanal nicht geändert: {}", e.toString());
        }
        running.cancel(true);
        return false;
    }

    String lock(Member member, VoiceChannel room) {
        return refusal(member, room.getIdLong()).orElseGet(() -> {
            Guild guild = room.getGuild();
            PermissionOverride now = room.getPermissionOverride(guild.getPublicRole());
            if (now != null && now.getDenied().contains(Permission.VOICE_CONNECT)) {
                return done(room.upsertPermissionOverride(guild.getPublicRole()).clear(Permission.VOICE_CONNECT)) ? "Der Kanal ist wieder offen für alle." : BUSY;
            }
            // Erst der eigene Zugang, sonst sperrt sich der Bot aus.
            return !done(room.upsertPermissionOverride(guild.getSelfMember()).grant(OWN)) || !done(room.upsertPermissionOverride(member).grant(OWN))
                    || !done(room.upsertPermissionOverride(guild.getPublicRole()).deny(Permission.VOICE_CONNECT)) ? BUSY : "Der Kanal ist geschlossen. Wer schon da ist, bleibt.";
        });
    }

    /** Ist die bisherige Person weg, kann eine andere aus dem Kanal übernehmen. */
    String take(Member member, VoiceChannel room) {
        Optional<Long> owner = owner(room.getIdLong());
        if (owner.isEmpty() || owner.get() == member.getIdLong()) {
            return owner.isEmpty() ? "Diesen Kanal hat der Bot nicht geöffnet." : "Der Kanal gehört dir schon.";
        }
        List<Long> here = room.getMembers().stream().map(Member::getIdLong).toList();
        if (!here.contains(member.getIdLong())) {
            return "Dafür musst du im Kanal sein.";
        }
        if (here.contains(owner.get())) {
            return "Die Person, der der Kanal gehört, ist noch da.";
        }
        db.sql("UPDATE discord_rooms SET owner_id = :owner WHERE channel_id = :id").param("owner", member.getIdLong())
                .param("id", room.getIdLong()).update();
        return "Der Kanal gehört jetzt dir.";
    }
}
