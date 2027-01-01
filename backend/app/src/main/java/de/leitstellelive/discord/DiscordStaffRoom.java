package de.leitstellelive.discord;

import de.leitstellelive.admin.ModerationService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.graphics.GalleryService;
import de.leitstellelive.missions.OwnMissions;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.sounds.SoundGallery;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.team.TeamApplications;
import de.leitstellelive.users.Role;
import java.sql.Types;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Eigener Bereich für das Team: Übersicht, Ankündigungen, Aufgaben, Bewerbungen, Abwesenheiten und Sprachkanäle. */
@Component
@ConditionalOnWebApplication
class DiscordStaffRoom {

    /** @param topic {@code null} bei Sprachkanälen */
    record Place(String key, String name, String topic) {
        boolean voice() {
            return topic == null;
        }
    }

    private record Task(long id, String title, String details, LocalDate due, String author, Long assigneeId, String assignee, Long channelId, Long messageId, boolean done) {

        String link(Guild guild) {
            return messageId == null ? "" : " · [öffnen](https://discord.com/channels/" + guild.getId() + "/" + channelId + "/" + messageId + ")";
        }
    }

    private record Absence(long memberId, String name, LocalDate from, LocalDate until, String reason, Long channelId, Long messageId) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordStaffRoom.class);
    static final String AREA = "category:staff";
    static final String AREA_NAME = "🧭 Teamzentrale";
    static final String APPLICATIONS = "channel:staff-applications";
    private static final String BOARD = "channel:staff-board";
    private static final String NEWS = "channel:staff-news";
    private static final String TASKS = "channel:staff-tasks";
    private static final String AWAY = "channel:staff-away";
    static final String VOICE = "voice:staff-";
    static final List<Place> PLACES = List.of(
            new Place(BOARD, "📌┃team-übersicht", "Was gerade ansteht und wer da ist. Aktualisiert sich von selbst."),
            new Place(NEWS, "📣┃team-ankündigungen", "Wichtiges für das ganze Team"),
            new Place(TASKS, "✅┃aufgaben", "Wer kümmert sich worum?"),
            new Place(APPLICATIONS, "📝┃bewerbungen", "Neue Bewerbungen für das Team"),
            new Place(AWAY, "🌴┃abwesenheiten", "Wer wann nicht da ist"),
            new Place(VOICE + "radio-1", "🎧 Team-Funk 1", null),
            new Place(VOICE + "radio-2", "🎧 Team-Funk 2", null),
            new Place(VOICE + "meeting", "🗣️ Teambesprechung", null),
            new Place(VOICE + "players", "🤝 Gespräch mit Spielern", null));

    private static final String TASK_NEW = "staff:task:new";
    private static final String AWAY_NEW = "staff:away:new";
    private static final String NEWS_NEW = "staff:news:new";
    private static final String TASK_FORM = "staff:task:adding";
    private static final String AWAY_FORM = "staff:away:adding";
    private static final String NEWS_FORM = "staff:news:adding";
    private static final String BACK = "staff:away:back";
    private static final Set<String> STEPS = Set.of("take", "free", "done", "open");
    private static final Pattern DAY = Pattern.compile("(\\d{1,2})\\.\\s*(\\d{1,2})\\.?\\s*(\\d{4}|\\d{2})?");
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("EE d. MMM", Locale.GERMAN);
    /** Ab dann erinnert der Bot an Fälliges. */
    private static final LocalTime MORNING = LocalTime.of(9, 0);
    private static final int MOST_TASKS = 50;
    private static final int SHOWN_TASKS = 12;
    private static final int SHOWN_ABSENCES = 15;
    private static final int AHEAD_DAYS = 14;
    /** Discord erlaubt 4.096 Zeichen, eine Zeile hat höchstens rund 300. */
    private static final int MOST_TEXT = 3_700;
    private static final int MOST_TASK_TEXT = 2_600;

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordCrew crew;
    private final DiscordNotices notices;
    private final DiscordTickets tickets;
    private final GameAddress address;
    private final Presence presence;
    private final TeamApplications applications;
    private final ModerationService moderation;
    private final GalleryService gallery;
    private final SoundGallery sounds;
    private final OwnMissions ownMissions;
    /** Was seit dem Start zuletzt in den festen Nachrichten stand, je Kanal. */
    private final Map<Long, String> shown = new HashMap<>();
    private boolean checked;

    DiscordStaffRoom(JdbcClient db, DiscordSettings settings, DiscordCrew crew, DiscordNotices notices, DiscordTickets tickets, GameAddress address, Presence presence,
                     TeamApplications applications, ModerationService moderation, GalleryService gallery, SoundGallery sounds, OwnMissions ownMissions) {
        this.db = db;
        this.settings = settings;
        this.crew = crew;
        this.notices = notices;
        this.tickets = tickets;
        this.address = address;
        this.presence = presence;
        this.applications = applications;
        this.moderation = moderation;
        this.gallery = gallery;
        this.sounds = sounds;
        this.ownMissions = ownMissions;
    }

    synchronized void tick(Guild guild) {
        if (!settings.options().team()) {
            return;
        }
        try {
            settle(guild);
        } catch (RuntimeException e) {
            // Etwa weil der Server schon die Höchstzahl an Kanälen hat. Die vorhandenen Kanäle laufen trotzdem weiter.
            LOG.warn("Teamzentrale auf Discord nicht ergänzt", e);
        }
        post(guild, NEWS, "📣 Ankündigungen für das Team", "Mit dem Knopf schreibst du allen im Team. Der Bot erwähnt dabei alle Teamränge.",
                ActionRow.of(Button.primary(NEWS_NEW, "Neue Ankündigung")));
        post(guild, TASKS, "✅ Aufgaben", "Leg an, was zu tun ist. Jede Aufgabe bekommt eine eigene Nachricht, dort übernimmst du sie oder hakst sie ab.\n\n"
                + "Hat sie einen Termin, erinnert der Bot an dem Tag morgens daran. Löschst du die Nachricht, ist auch die Aufgabe weg.", ActionRow.of(Button.primary(TASK_NEW, "Neue Aufgabe")));
        post(guild, APPLICATIONS, "📝 Bewerbungen", "Bewirbt sich jemand für das Team, steht es hier. Wer es ist und was in der Bewerbung steht, siehst du nur im Admin-Bereich.",
                page("/admin/bewerbungen", "Zu den Bewerbungen"));
        post(guild, AWAY, "🌴 Abwesenheiten", "Urlaub, Prüfungen oder einfach keine Zeit? Trag dich ein, dann weiß das Team Bescheid. Ist die Zeit um, verschwindet der Eintrag von selbst.",
                ActionRow.of(Button.primary(AWAY_NEW, "Abwesend melden"), Button.secondary(BACK, "Ich bin wieder da")));
        tidy(guild);
        remind(guild);
        board(guild);
    }

    /** Auf schon eingerichteten Servern kommt der Bereich von selbst dazu. Was jemand davon gelöscht hat, bleibt weg. */
    private void settle(Guild guild) {
        long id = guild.getIdLong();
        List<Place> missing = PLACES.stream().filter(p -> settings.object(id, p.key).isEmpty()).toList();
        OptionalLong logs = settings.object(id, DiscordSetup.LOG_AREA);
        if (missing.isEmpty() || logs.isEmpty() || !guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES, Permission.VOICE_CONNECT)) {
            return;
        }
        OptionalLong known = settings.object(id, AREA);
        Category area = known.isPresent() ? guild.getCategoryById(known.getAsLong()) : null;
        if (known.isPresent() && area == null) {
            return;
        }
        if (area == null) {
            ChannelAction<Category> action = closed(guild.createCategory(settings.options().category(AREA_NAME)), guild);
            OptionalLong below = settings.object(id, DiscordSetup.TICKETS);
            Category next = guild.getCategoryById((below.isPresent() && guild.getCategoryById(below.getAsLong()) != null ? below : logs).getAsLong());
            if (next != null) {
                // Bei gleicher Position steht der ältere Bereich oben.
                action = action.setPosition(Math.max(0, next.getPositionRaw() - 1));
            }
            area = action.complete();
            settings.remember(id, AREA, area.getIdLong());
        }
        for (Place place : missing) {
            GuildChannel channel = place.voice() ? voice(guild.createVoiceChannel(place.name, area), guild).complete()
                    : closed(guild.createTextChannel(place.name, area).setTopic(place.topic), guild).complete();
            settings.remember(id, place.key, channel.getIdLong());
        }
    }

    /** Im Sprachkanal muss das Team auch eintreten dürfen, alle anderen nicht einmal dann, wenn sie ihn sehen. */
    private <T extends GuildChannel> ChannelAction<T> voice(ChannelAction<T> action, Guild guild) {
        action.addPermissionOverride(guild.getPublicRole(), Set.of(), DiscordSetup.SEE)
                .addPermissionOverride(guild.getSelfMember(), DiscordSetup.allowed(), Set.of());
        allow(action, guild, DiscordSetup.allowed());
        return action;
    }

    private void allow(ChannelAction<?> action, Guild guild, Set<Permission> allowed) {
        crew.team(guild).forEach(role -> action.addRolePermissionOverride(role.getIdLong(), allowed, Set.of()));
    }

    private <T extends GuildChannel> ChannelAction<T> closed(ChannelAction<T> action, Guild guild) {
        action.addPermissionOverride(guild.getPublicRole(), Set.of(), DiscordTickets.HIDDEN).addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of());
        allow(action, guild, DiscordSetup.TALK);
        return action;
    }

    /** Leer, wenn es den Kanal nicht gibt oder der Bot dort nicht schreiben darf. */
    Optional<StandardGuildMessageChannel> channel(Guild guild, String key) {
        return settings.options().team() ? settings.channel(guild, key).filter(StandardGuildMessageChannel::canTalk) : Optional.empty();
    }

    /** Feste Nachricht eines Kanals, geht nur bei Änderungen hinaus. */
    private void post(Guild guild, String key, String title, String text, ActionRow... rows) {
        channel(guild, key).ifPresent(channel -> {
            List<ActionRow> used = Arrays.stream(rows).filter(Objects::nonNull).toList();
            String now = title + text + used.size();
            if (!now.equals(shown.get(channel.getIdLong()))) {
                notices.write(channel, "text:" + key, embed(guild, settings.options().rgb()).setTitle(title).setDescription(text), used);
                shown.put(channel.getIdLong(), now);
            }
        });
    }

    private static EmbedBuilder embed(Guild guild, int color) {
        return DiscordEmbeds.of(guild.getJDA().getSelfUser(), color);
    }

    private ActionRow page(String path, String label) {
        return address.known().map(url -> ActionRow.of(Button.link(url.replaceAll("/+$", "") + path, label))).orElse(null);
    }

    private void board(Guild guild) {
        if (channel(guild, BOARD).isEmpty()) {
            return;
        }
        List<String> below = ModerationNews.below(Role.MODERATOR).stream().map(Role::name).toList();
        long review = moderation.countOpen(Role.MODERATOR) + gallery.countOpen(below) + sounds.countOpen(below) + ownMissions.countOpen(below);
        long open = count("SELECT (SELECT count(*) FROM tickets WHERE state <> 'DONE') + (SELECT count(*) FROM discord_tickets WHERE guild_id = :guild AND closed_at IS NULL AND channel_id IS NOT NULL)", guild);
        long waiting = count("SELECT count(*) FROM tickets t WHERE :guild > 0 AND " + TicketService.NEEDS_ANSWER, guild);
        long fresh = applications.countNew();
        StringBuilder text = new StringBuilder()
                .append("🟢 **").append(presence.onlineCount()).append("** im Spiel\n")
                .append("🎫 **").append(open).append("** ").append(open == 1 ? "offenes Ticket" : "offene Tickets").append(waiting == 0 ? "" : waiting == 1 ? ", **1** wartet auf euch" : ", **" + waiting + "** warten auf euch").append('\n')
                .append("🛡️ **").append(review).append("** zu prüfen in der Moderation\n")
                .append("📝 **").append(fresh).append("** ").append(fresh == 1 ? "neue Bewerbung" : "neue Bewerbungen");
        List<Task> tasks = tasks(guild, "done_at IS NULL ORDER BY due NULLS LAST, id");
        text.append("\n\n**Aufgaben**");
        LocalDate today = today();
        tasks.stream().limit(SHOWN_TASKS).filter(t -> text.length() < MOST_TASK_TEXT).forEach(t -> text.append('\n').append(t.due != null && t.due.isBefore(today) ? "🔴 " : t.assignee == null ? "⚪ " : "🟡 ")
                .append(DiscordAlliances.plain(DiscordTickets.cut(t.title, 60))).append(" · ").append(t.assignee == null ? "frei" : DiscordAlliances.plain(DiscordTickets.cut(t.assignee, 32)))
                .append(t.due == null ? "" : " · bis " + t.due.format(SHOWN)).append(t.link(guild)));
        text.append(tasks.isEmpty() ? "\nNichts offen. 🎉" : tasks.size() > SHOWN_TASKS ? "\n… und " + (tasks.size() - SHOWN_TASKS) + " weitere" : "");
        List<Absence> away = absences(guild).stream().filter(a -> !a.from.isAfter(today.plusDays(AHEAD_DAYS))).toList();
        text.append("\n\n**Abwesend**");
        away.stream().limit(SHOWN_ABSENCES).filter(a -> text.length() < MOST_TEXT).forEach(a -> text.append("\n🌴 ").append(DiscordAlliances.plain(a.name)).append(a.from.isAfter(today) ? " ab " + a.from.format(SHOWN) : "").append(" bis ").append(a.until.format(SHOWN)));
        text.append(away.isEmpty() ? "\nAlle da." : away.size() > SHOWN_ABSENCES ? "\n… und " + (away.size() - SHOWN_ABSENCES) + " weitere" : "");
        post(guild, BOARD, "📌 Team-Übersicht", text.toString(), ActionRow.of(Button.primary(TASK_NEW, "Neue Aufgabe"), Button.secondary(AWAY_NEW, "Abwesend melden"),
                Button.secondary(NEWS_NEW, "Neue Ankündigung")), page("/admin", "Zum Admin-Bereich"));
    }

    private long count(String sql, Guild guild) {
        return db.sql(sql).param("guild", guild.getIdLong()).query(Long.class).single();
    }

    private static LocalDate today() {
        return LocalDate.now(DiscordGames.ZONE);
    }

    private List<Task> tasks(Guild guild, String where) {
        return db.sql("SELECT * FROM discord_tasks WHERE guild_id = :guild AND " + where).param("guild", guild.getIdLong())
                .query((rs, i) -> new Task(rs.getLong("id"), rs.getString("title"), rs.getString("details"), rs.getObject("due", LocalDate.class), rs.getString("author"),
                        rs.getObject("assignee_id", Long.class), rs.getString("assignee"), rs.getObject("channel_id", Long.class), rs.getObject("message_id", Long.class), rs.getObject("done_at") != null)).list();
    }

    private List<Absence> absences(Guild guild) {
        return db.sql("SELECT * FROM discord_absences WHERE guild_id = :guild ORDER BY from_day, until_day, id").param("guild", guild.getIdLong())
                .query((rs, i) -> new Absence(rs.getLong("member_id"), rs.getString("name"), rs.getObject("from_day", LocalDate.class), rs.getObject("until_day", LocalDate.class), rs.getString("reason"),
                        rs.getObject("channel_id", Long.class), rs.getObject("message_id", Long.class))).list();
    }

    /** Abgelaufenes verschwindet, und was nach einem Neuaufbau keine Nachricht mehr hat, bekommt eine neue. */
    private void tidy(Guild guild) {
        for (Absence a : absences(guild)) {
            if (a.until.isBefore(today())) {
                remove(guild, a);
            } else {
                channel(guild, AWAY).filter(c -> a.messageId == null || a.channelId != c.getIdLong()).ifPresent(c -> show(c, a));
            }
        }
        if (!checked) {
            // Während der Bot weg war, kann jemand Nachrichten gelöscht haben. Dann ist die Aufgabe weg wie sonst auch.
            tasks(guild, "done_at IS NULL AND message_id IS NOT NULL").forEach(t -> missing(guild, TASKS, t.channelId, t.messageId));
            absences(guild).stream().filter(a -> a.messageId != null).forEach(a -> missing(guild, AWAY, a.channelId, a.messageId));
            checked = true;
        }
        channel(guild, TASKS).ifPresent(c -> tasks(guild, "done_at IS NULL AND (message_id IS NULL OR channel_id <> " + c.getId() + ") ORDER BY id LIMIT 10").forEach(t -> show(c, t)));
    }

    private void missing(Guild guild, String key, long channelId, long messageId) {
        channel(guild, key).filter(c -> c.getIdLong() == channelId).ifPresent(c -> {
            try {
                c.retrieveMessageById(messageId).complete();
            } catch (ErrorResponseException e) {
                if (e.getErrorResponse() == ErrorResponse.UNKNOWN_MESSAGE) {
                    deleted(List.of(messageId));
                }
            }
        });
    }

    /** Nach jeder neuen Verbindung: Was in der Zwischenzeit auf Discord passiert ist, hat der Bot nicht mitbekommen. */
    synchronized void connected() {
        checked = false;
        shown.clear();
    }

    private void remind(Guild guild) {
        if (LocalTime.now(DiscordGames.ZONE).isBefore(MORNING)) {
            return;
        }
        channel(guild, TASKS).ifPresent(channel -> tasks(guild, "done_at IS NULL AND due <= (now() AT TIME ZONE 'Europe/Berlin')::date AND reminded_on IS NULL ORDER BY id LIMIT 10").forEach(t -> {
            // Vor dem Senden: Lieber fehlt eine Erinnerung, als dass sie jede Minute kommt.
            db.sql("UPDATE discord_tasks SET reminded_on = (now() AT TIME ZONE 'Europe/Berlin')::date WHERE id = :id").param("id", t.id).update();
            channel.sendMessageEmbeds(embed(guild, DiscordEmbeds.BUSY).setTitle(t.due.isBefore(today()) ? "⏰ Überfällig" : "⏰ Heute fällig")
                            .setDescription("**" + DiscordAlliances.plain(t.title) + "**" + t.link(guild) + (t.assignee == null ? "\nNoch kümmert sich niemand darum." : "")).build())
                    .setContent(t.assigneeId == null ? null : "<@" + t.assigneeId + ">").setAllowedMentions(Set.of(Message.MentionType.USER)).complete();
        }));
    }

    /** Formular zu einem Knopf, leer bei allen anderen Knöpfen. */
    Optional<Modal> form(String button) {
        return Optional.ofNullable(switch (button) {
            case TASK_NEW -> Modal.create(TASK_FORM, "Neue Aufgabe").addComponents(
                    Label.of("Was ist zu tun?", TextInput.create("title", TextInputStyle.SHORT).setRequiredRange(3, 100).build()),
                    Label.of("Beschreibung", "Muss nicht sein", TextInput.create("text", TextInputStyle.PARAGRAPH).setRequired(false).setMaxLength(1500).build()),
                    Label.of("Bis wann?", "Zum Beispiel 24.12., heute oder morgen. Leer: ohne Termin", TextInput.create("due", TextInputStyle.SHORT).setRequired(false).setMaxLength(20).build())).build();
            case AWAY_NEW -> Modal.create(AWAY_FORM, "Abwesend melden").addComponents(
                    Label.of("Ab wann?", "Zum Beispiel 24.12., heute oder morgen", TextInput.create("from", TextInputStyle.SHORT).setRequiredRange(3, 20).setValue("heute").build()),
                    Label.of("Bis wann?", "Der letzte Tag, an dem du nicht da bist", TextInput.create("until", TextInputStyle.SHORT).setRequiredRange(3, 20).build()),
                    Label.of("Grund", "Muss nicht sein. Das ganze Team liest mit, schreib also nichts zu Persönliches", TextInput.create("reason", TextInputStyle.SHORT).setRequired(false).setMaxLength(150).build())).build();
            case NEWS_NEW -> Modal.create(NEWS_FORM, "Neue Ankündigung").addComponents(
                    Label.of("Überschrift", TextInput.create("title", TextInputStyle.SHORT).setRequiredRange(3, 100).build()),
                    Label.of("Text", "Das ganze Team wird erwähnt", TextInput.create("text", TextInputStyle.PARAGRAPH).setRequiredRange(3, 3500).build())).build();
            default -> null;
        });
    }

    /** Knöpfe ohne Formular. */
    synchronized String pressed(Member member, String button) {
        Guild guild = member.getGuild();
        if (button.equals(BACK)) {
            List<Absence> mine = absences(guild).stream().filter(a -> a.memberId == member.getIdLong()).toList();
            mine.forEach(a -> remove(guild, a));
            refresh(guild);
            return mine.isEmpty() ? "Du bist gar nicht abwesend gemeldet." : "Schön, dass du wieder da bist! Der Eintrag ist weg.";
        }
        String[] parts = button.split(":");
        if (parts.length != 4 || !parts[1].equals("task") || !STEPS.contains(parts[2])) {
            throw ApiException.badRequest("Diesen Knopf gibt es nicht mehr.");
        }
        long id = Long.parseLong(parts[3]);
        Task before = tasks(guild, "id = " + id).stream().findFirst().orElseThrow(() -> ApiException.notFound("Diese Aufgabe gibt es nicht mehr."));
        String set = switch (parts[2]) {
            case "take" -> "assignee_id = :me, assignee = :name";
            case "free" -> "assignee_id = NULL, assignee = NULL";
            // Wer abhakt, ohne dass sich vorher jemand gekümmert hat, hat es wohl selbst erledigt.
            case "done" -> "done_at = now(), assignee_id = coalesce(assignee_id, :me), assignee = coalesce(assignee, :name)";
            default -> "done_at = NULL";
        };
        if (before.done != parts[2].equals("open") || parts[2].equals("take") && before.assigneeId != null) {
            show(guild, before);
            return before.done ? "Diese Aufgabe ist schon erledigt." : before.assigneeId != null && parts[2].equals("take") ? "Darum kümmert sich schon " + DiscordAlliances.plain(before.assignee) + "." : "Diese Aufgabe ist schon offen.";
        }
        db.sql("UPDATE discord_tasks SET " + set + " WHERE id = :id").params(Map.of("me", member.getIdLong(), "name", member.getEffectiveName(), "id", id)).update();
        tasks(guild, "id = " + id).forEach(t -> show(guild, t));
        refresh(guild);
        return switch (parts[2]) {
            case "take" -> "Danke, die Aufgabe ist jetzt deine.";
            case "free" -> "Die Aufgabe ist wieder frei.";
            case "done" -> "Erledigt, danke! 🎉";
            default -> "Die Aufgabe ist wieder offen.";
        };
    }

    /** Ausgefülltes Formular. @param value liefert den Inhalt eines Felds, leer statt {@code null} */
    synchronized String submitted(Member member, String form, Function<String, String> value) {
        String answer = switch (form) {
            case TASK_FORM -> addTask(member, value.apply("title").strip(), value.apply("text").strip(), value.apply("due"));
            case AWAY_FORM -> addAbsence(member, value.apply("from"), value.apply("until"), value.apply("reason").strip());
            case NEWS_FORM -> announce(member, value.apply("title").strip(), value.apply("text").strip());
            default -> throw ApiException.badRequest("Dieses Formular gibt es nicht mehr.");
        };
        refresh(member.getGuild());
        return answer;
    }

    /** Die Übersicht soll nicht erst mit der nächsten Minute stimmen. Klappt es nicht, holt der Takt es nach. */
    private void refresh(Guild guild) {
        try {
            board(guild);
        } catch (RuntimeException e) {
            LOG.warn("Team-Übersicht auf Discord nicht erneuert", e);
        }
    }

    private StandardGuildMessageChannel room(Guild guild, String key) {
        return channel(guild, key).orElseThrow(() -> ApiException.conflict("Der Kanal dafür fehlt, oder der Bot darf dort nicht schreiben. Im Admin-Bereich legt ihn „Bot und Aufbau“ mit „Nur ergänzen“ wieder an."));
    }

    private String addTask(Member member, String title, String text, String due) {
        Guild guild = member.getGuild();
        StandardGuildMessageChannel channel = room(guild, TASKS);
        LocalDate day = due.isBlank() ? null : day(due);
        if (day != null && day.isBefore(today())) {
            throw ApiException.badRequest("Der Termin liegt schon in der Vergangenheit.");
        }
        if (title.isEmpty()) {
            throw ApiException.badRequest("Schreib dazu, was zu tun ist.");
        }
        if (tasks(guild, "done_at IS NULL").size() >= MOST_TASKS) {
            throw ApiException.conflict("Es sind schon " + MOST_TASKS + " Aufgaben offen. Hakt erst ein paar ab.");
        }
        long id = db.sql("INSERT INTO discord_tasks (guild_id, title, details, due, author_id, author) VALUES (:guild, :title, :details, :due, :author, :name) RETURNING id")
                .param("guild", guild.getIdLong()).param("title", title).param("details", text).param("due", day, Types.DATE).param("author", member.getIdLong()).param("name", member.getEffectiveName())
                .query(Long.class).single();
        try {
            tasks(guild, "id = " + id).forEach(t -> show(channel, t));
        } catch (RuntimeException e) {
            db.sql("DELETE FROM discord_tasks WHERE id = :id").param("id", id).update();
            throw e;
        }
        return "Die Aufgabe steht in <#" + channel.getId() + ">.";
    }

    private void show(Guild guild, Task task) {
        Optional<StandardGuildMessageChannel> channel = channel(guild, TASKS);
        channel.ifPresent(c -> show(c, task));
    }

    /** Erneuert die Nachricht der Aufgabe oder schreibt sie neu. */
    private void show(StandardGuildMessageChannel channel, Task t) {
        LocalDate today = today();
        EmbedBuilder embed = embed(channel.getGuild(), t.done ? DiscordEmbeds.GOOD : t.assignee == null ? DiscordEmbeds.OPEN : DiscordEmbeds.BUSY)
                .setTitle((t.done ? "✅ " : t.assignee == null ? "⚪ " : "🟡 ") + DiscordAlliances.plain(t.title)).setDescription(t.details.isEmpty() ? null : t.details)
                .addField(t.done ? "Erledigt von" : "Zuständig", t.assignee == null ? "noch niemand" : DiscordAlliances.plain(t.assignee), true)
                .addField("Angelegt von", DiscordAlliances.plain(t.author), true);
        if (t.due != null) {
            embed.addField("Bis", t.due.format(SHOWN) + (t.due.getYear() == today.getYear() ? "" : " " + t.due.getYear()), true);
        }
        List<ActionRow> rows = List.of(t.done ? ActionRow.of(Button.secondary("staff:task:open:" + t.id, "Wieder öffnen"))
                : ActionRow.of(t.assigneeId == null ? Button.primary("staff:task:take:" + t.id, "Übernehmen") : Button.secondary("staff:task:free:" + t.id, "Freigeben"),
                        Button.success("staff:task:done:" + t.id, "Erledigt")));
        write(channel, "discord_tasks", "id", t.id, t.channelId, t.messageId, embed, rows);
    }

    private void show(StandardGuildMessageChannel channel, Absence a) {
        write(channel, "discord_absences", "member_id", a.memberId, a.channelId, a.messageId, embed(channel.getGuild(), settings.options().rgb())
                .setTitle("🌴 " + DiscordAlliances.plain(a.name)).setDescription((a.from.equals(a.until) ? "Am " + a.from.format(SHOWN) : a.from.format(SHOWN) + " bis " + a.until.format(SHOWN))
                        + (a.reason.isEmpty() ? "" : "\n" + DiscordAlliances.plain(a.reason))), List.of());
    }

    private void write(StandardGuildMessageChannel channel, String table, String column, long id, Long channelId, Long messageId, EmbedBuilder embed, Collection<ActionRow> rows) {
        if (messageId != null && channelId == channel.getIdLong()) {
            channel.editMessageEmbedsById(messageId, embed.build()).setComponents(rows).complete();
            return;
        }
        long sent = channel.sendMessageEmbeds(embed.build()).setComponents(rows).complete().getIdLong();
        db.sql("UPDATE " + table + " SET channel_id = :channel, message_id = :message WHERE guild_id = :guild AND " + column + " = :id")
                .param("channel", channel.getIdLong()).param("message", sent).param("guild", channel.getGuild().getIdLong()).param("id", id).update();
    }

    private String addAbsence(Member member, String from, String until, String reason) {
        Guild guild = member.getGuild();
        StandardGuildMessageChannel channel = room(guild, AWAY);
        LocalDate next = day(from);
        LocalDate end = day(until);
        // Ohne Jahr kann auch ein Urlaub gemeint sein, der schon begonnen hat.
        LocalDate before = next.minusYears(1);
        LocalDate start = next.isAfter(end) && before.isAfter(today().minusDays(60)) ? before : next;
        if (end.isBefore(start)) {
            throw ApiException.badRequest("Das Ende liegt vor dem Anfang.");
        }
        if (end.isBefore(today())) {
            throw ApiException.badRequest("Das ist schon vorbei.");
        }
        if (ChronoUnit.DAYS.between(today(), end) > 366) {
            throw ApiException.badRequest("Mehr als ein Jahr im Voraus geht nicht.");
        }
        absences(guild).stream().filter(a -> a.memberId == member.getIdLong()).forEach(a -> remove(guild, a));
        Absence mine = new Absence(member.getIdLong(), member.getEffectiveName(), start, end, reason, null, null);
        db.sql("INSERT INTO discord_absences (guild_id, member_id, name, from_day, until_day, reason) VALUES (:guild, :member, :name, :from, :until, :reason)")
                .param("guild", guild.getIdLong()).param("member", mine.memberId).param("name", mine.name).param("from", start).param("until", end).param("reason", reason).update();
        show(channel, mine);
        return "Eingetragen bis " + end.format(SHOWN) + ". Bist du früher zurück, drück in <#" + channel.getId() + "> auf „Ich bin wieder da“.";
    }

    private void remove(Guild guild, Absence a) {
        db.sql("DELETE FROM discord_absences WHERE guild_id = :guild AND member_id = :member").param("guild", guild.getIdLong()).param("member", a.memberId).update();
        StandardGuildMessageChannel channel = a.messageId == null ? null : guild.getChannelById(StandardGuildMessageChannel.class, a.channelId);
        if (channel != null) {
            try {
                channel.deleteMessageById(a.messageId).complete();
            } catch (ErrorResponseException e) {
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                    throw e;
                }
            }
        }
    }

    private String announce(Member member, String title, String text) {
        Guild guild = member.getGuild();
        StandardGuildMessageChannel channel = room(guild, NEWS);
        String team = String.join(" ", crew.team(guild).stream().map(net.dv8tion.jda.api.entities.Role::getAsMention).toList());
        channel.sendMessageEmbeds(embed(guild, settings.options().rgb()).setTitle("📣 " + title).setDescription(text)
                        .setAuthor(member.getEffectiveName(), null, member.getEffectiveAvatarUrl()).build())
                .setContent(team.isEmpty() ? null : team).setAllowedMentions(Set.of(Message.MentionType.ROLE)).complete();
        return "Deine Ankündigung steht in <#" + channel.getId() + ">.";
    }

    /** Mit der Nachricht verschwindet auch die Aufgabe oder Abwesenheit. */
    synchronized void deleted(List<Long> messages) {
        if (!messages.isEmpty()) {
            // Es kann auch eine der festen Nachrichten sein, die kommt dann wieder.
            shown.clear();
            db.sql("DELETE FROM discord_tasks WHERE message_id IN (:ids)").param("ids", messages).update();
            db.sql("DELETE FROM discord_absences WHERE message_id IN (:ids)").param("ids", messages).update();
        }
    }

    /** Erledigtes bleibt noch 90 Tage in der Datenbank, damit es sich wieder öffnen lässt. */
    void cleanup() {
        db.sql("DELETE FROM discord_tasks WHERE done_at < now() - interval '90 days'").update();
    }

    /** Ohne Jahr gilt das nächste Mal, dass es diesen Tag gibt. */
    static LocalDate day(String text) {
        String typed = text.strip().toLowerCase(Locale.GERMAN);
        LocalDate today = today();
        if (typed.equals("heute") || typed.equals("morgen") || typed.equals("übermorgen")) {
            return today.plusDays(typed.equals("heute") ? 0 : typed.equals("morgen") ? 1 : 2);
        }
        Matcher match = DAY.matcher(typed);
        if (match.matches()) {
            try {
                int day = Integer.parseInt(match.group(1));
                int month = Integer.parseInt(match.group(2));
                if (match.group(3) != null) {
                    int year = Integer.parseInt(match.group(3));
                    return LocalDate.of(year < 100 ? 2000 + year : year, month, day);
                }
                LocalDate date = LocalDate.of(today.getYear(), month, day);
                return date.isBefore(today) ? date.plusYears(1) : date;
            } catch (DateTimeException e) {
                throw ApiException.badRequest("Den Tag „" + DiscordAlliances.plain(text.strip()) + "“ gibt es nicht.");
            }
        }
        throw ApiException.badRequest("Schreib den Tag zum Beispiel so: 24.12. oder 24.12." + today.getYear() + ". Auch „heute“ und „morgen“ gehen.");
    }
}
