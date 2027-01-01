package de.leitstellelive.discord;

import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.entities.IPermissionHolder;
import java.util.Optional;
import java.util.Objects;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.HashMap;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordLayout.Access;
import de.leitstellelive.discord.DiscordLayout.Section;
import de.leitstellelive.discord.DiscordSettings.Options;
import de.leitstellelive.discord.DiscordSettings.Pick;
import java.time.Instant;
import java.util.concurrent.locks.LockSupport;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Invite;
import net.dv8tion.jda.api.entities.ISnowflake;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.attribute.IPermissionContainer;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.requests.restaction.order.ChannelOrderAction;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;

/**
 * Legt Rollen, Kanäle und Texte an. Vorhandenes bleibt, ein weiterer Lauf ergänzt nur und bringt die Texte des Bots
 * auf den neuen Stand. Nur auf ausdrücklichen Wunsch löscht er vorher alles oder stellt Aussehen und Rechte neu ein.
 */
final class DiscordSetup {

    /** {@code EXTEND} ergänzt Fehlendes, {@code STYLE} setzt dazu Namen, Farben, Reihenfolge und Rechte, {@code RESET} löscht vorher alles. */
    enum Mode { EXTEND, STYLE, RESET }

    static final String EVERYONE = "everyone";
    static final String LINKED = "linked";
    static final String UNLINKED = "unlinked";
    /** Die Rolle, die der Bot sich selbst gibt. Um sie kümmert sich {@link DiscordBase}. */
    static final String BOT = "bot";
    static final String LEVELS_HEAD = "sep:levels";
    static final String PING_NEWS = "ping:news";
    static final String PING_UPDATES = "ping:updates";
    static final String PING_EVENTS = "ping:events";
    static final String PING_GLOBALS = "ping:globals";
    static final String PING_TIKTOK = "ping:tiktok";
    static final String PING_INSTAGRAM = "ping:instagram";
    /** Benachrichtigungen, die sich jeder selbst ein- und ausschaltet. */
    static final List<String> PINGS = List.of(PING_NEWS, PING_UPDATES, PING_EVENTS, PING_GLOBALS, PING_TIKTOK, PING_INSTAGRAM);
    /** Rollen, die der Bot immer anlegt, von oben nach unten. Die Rollen zur Wahl folgen auf {@code sep:picks}, die für Stufen auf {@code sep:levels}. */
    static final List<String> OWN_ROLES = List.of(BOT, "sep:team", DiscordGrants.HEAD, "sep:game",
            LINKED, UNLINKED, DiscordAllianceRanks.AREAS_HEAD, DiscordAllianceRanks.RANKS_HEAD, LEVELS_HEAD, "sep:picks", "sep:pings", PING_NEWS, PING_UPDATES, PING_EVENTS,
            PING_GLOBALS, PING_TIKTOK, PING_INSTAGRAM);

    static final String NEWS = "channel:news";
    static final String UPDATES = "channel:updates";
    static final String EVENTS = "channel:events";
    static final String GLOBALS = "channel:globals";
    static final String ADS = "channel:ads";
    static final String TIKTOK = "channel:tiktok";
    static final String INSTAGRAM = "channel:instagram";
    static final String CREATORS = "channel:creators";
    static final String SITES = "channel:sites";
    static final String TICKETS = "category:tickets";
    static final String LOG = "channel:log";
    static final String TICKET_BOARD = "channel:ticketboard";
    static final String MOD_LOG = "channel:modlog";
    /** Nur für das Team, hier stehen Namen neuer Konten. */
    static final String SIGNUPS = "channel:signups";
    static final String FEEDBACK = "channel:feedback";
    static final String FEEDBACK_NAME = "⭐┃feedback";
    static final String FEEDBACK_TOPIC = "Was Spieler auf Fragen in Pop-ups antworten";
    static final String LOG_AREA = "category:log";
    /** Der Bereich „Protokolle“ mit allen Kanälen, die der Bot dort anlegt. */
    static final List<String> LOGS = List.of(LOG_AREA, TICKET_BOARD, LOG, MOD_LOG, SIGNUPS, FEEDBACK);
    static final String JOINS = "channel:joins";
    static final String LINK = "channel:link";
    static final String HALL = "channel:hall";
    static final String QUIZ = "channel:quiz";
    static final String QUESTIONS = "channel:questions";
    static final String GIVEAWAYS = "channel:giveaways";
    static final String CODES = "channel:codes";
    /** Wer ihn betritt, bekommt einen eigenen Sprachkanal. */
    static final String ROOM_DOOR = "voice:door";

    /** Rechte für Mitglieder eines Tickets und das Team. */
    static final Set<Permission> TALK = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY,
            Permission.MESSAGE_ATTACH_FILES, Permission.MESSAGE_EMBED_LINKS);
    static final Set<Permission> WRITE = EnumSet.of(Permission.MESSAGE_SEND, Permission.CREATE_PUBLIC_THREADS,
            Permission.CREATE_PRIVATE_THREADS, Permission.MESSAGE_SEND_IN_THREADS);
    /** Was alle anderen in den Kanälen des Teams nicht dürfen. */
    static final Set<Permission> SEE = EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT);

    /** Ohne diese Rechte richtet der Bot nichts ein. Rechte kann er nur vergeben, wenn er sie selbst hat. */
    static final Set<Permission> NEEDED = EnumSet.of(Permission.MANAGE_ROLES, Permission.MANAGE_CHANNEL,
            Permission.VOICE_CONNECT, Permission.CREATE_PUBLIC_THREADS, Permission.CREATE_PRIVATE_THREADS,
            Permission.MESSAGE_SEND_IN_THREADS);
    /** Für den Einladungslink. Fehlt davon etwas, lässt der Bot das Betroffene aus. */
    static final Set<Permission> INVITED = DiscordRights.permissions();

    static {
        NEEDED.addAll(TALK);
        INVITED.addAll(NEEDED);
        INVITED.add(Permission.MANAGE_SERVER);
        // Emojis und Sticker, siehe DiscordArt.
        INVITED.add(Permission.CREATE_GUILD_EXPRESSIONS);
        INVITED.add(Permission.MANAGE_GUILD_EXPRESSIONS);
        // Nur damit kann er sich die eigene Rolle geben, siehe DiscordBase.
        INVITED.add(Permission.ADMINISTRATOR);
    }

    private final Guild guild;
    private final DiscordSettings settings;
    private final Options options;
    private final Consumer<String> log;
    /** Vorher alles löschen. */
    private final boolean reset;
    /** Aussehen und Rechte auch bei Vorhandenem neu setzen. */
    private final boolean style;
    private final DiscordLook look;
    private final DiscordRanks ranks;
    private final DiscordCrew crew;
    /** Wer Tickets sieht und in Kanälen zum Lesen schreibt. */
    private final List<Role> staff = new ArrayList<>();
    /** Wer die Protokolle sieht. */
    private final List<Role> readers = new ArrayList<>();
    /** Alle Teamränge. */
    private final List<Role> team = new ArrayList<>();
    private final List<Role> roles = new ArrayList<>();
    private final List<Category> categories = new ArrayList<>();
    /** Alle eingerichteten Kanäle, in jedem Bereich von oben nach unten. */
    private final List<GuildChannel> channels = new ArrayList<>();
    /** Adresse des Spiels, leer ohne Domain. */
    private final Optional<String> url;
    /** Rechte, die der Bot nicht vergeben kann, weil sie ihm selbst fehlen. */
    private final Set<Permission> skipped = EnumSet.noneOf(Permission.class);
    /** Nach dem Leeren kennt die Bibliothek gelöschte Rollen des Bots noch kurz, deshalb zählen die vorher bestimmten Rechte. */
    private Set<Permission> own;

    DiscordSetup(Guild guild, DiscordSettings settings, Options options, Mode mode, DiscordLook look, DiscordRanks ranks, DiscordCrew crew, Optional<String> url, Consumer<String> log) {
        this.url = url;
        this.ranks = ranks;
        this.crew = crew;
        this.guild = guild;
        this.settings = settings;
        this.options = options;
        this.log = log;
        this.look = look;
        this.reset = mode == Mode.RESET;
        this.style = mode != Mode.EXTEND;
    }

    void run() {
        List<Permission> missing = NEEDED.stream().filter(p -> !guild.getSelfMember().hasPermission(p)).toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Dem Bot fehlen Rechte auf dem Server: "
                    + String.join(", ", missing.stream().map(Permission::getName).toList())
                    + ". Lade ihn über den Einladungslink noch einmal ein.");
        }
        try {
            // Vor dem Löschen, denn gespeicherte Einstellungen können älter sein als die heutigen Regeln.
            DiscordSettings.check(options);
        } catch (ApiException e) {
            throw new IllegalStateException("Es wurde nichts geändert. Die Einstellungen passen nicht: " + e.getMessage()
                    + " Ändere und speichere sie zuerst.");
        }
        own = lasting(false);
        if (reset) {
            clear();
        } else {
            renameKeys();
        }
        if (style) {
            everyone();
        }
        roles();

        glance();
        // Beim bloßen Ergänzen ziehen vorhandene Kanäle nicht um, ein neuer Bereich bliebe leer.
        boolean split = style || known("category:news") || !known("category:start");
        Category start = category("category:start", "🚨 Leitstelle", Access.READ, true);
        StandardGuildMessageChannel welcome = channel("channel:welcome", start, "👋┃willkommen", "Start hier", Access.READ, true);
        StandardGuildMessageChannel rules = channel("channel:rules", start, "📜┃regeln", "Was hier gilt", Access.READ, true);
        message("text:rules", rules, "regeln", embed(options.rules()), List.of());
        List<Button> links = new ArrayList<>();
        url.ifPresent(address -> links.add(Button.link(address, "Zum Spiel").withEmoji(Emoji.fromUnicode("🌐"))));
        if (options.life().sites().on()) {
            links.add(link("🌐", "Alle Links", channel(SITES, start, DiscordSites.NAME, DiscordSites.TOPIC, Access.READ, true)));
        }
        links.add(link("📜", "Regeln", rules));
        links.add(link("🎭", "Rollen", picks(start)));
        if (options.link().on()) {
            StandardGuildMessageChannel link =
                    channel(LINK, start, "🔗┃konto-verknüpfen", "Verbinde Discord mit deinem Spielkonto", Access.READ, true);
            message("text:link", link, "konto", embed(options.link().text()), List.of(ActionRow.of(
                    Button.success("link:enter", "Code eingeben").withEmoji(Emoji.fromUnicode("🔗")),
                    Button.secondary("link:profile", "Mein Profil").withEmoji(Emoji.fromUnicode("🪪")))));
            links.add(link("🔗", "Verknüpfen", link));
        }
        if (options.tickets()) {
            StandardGuildMessageChannel tickets =
                    channel("channel:tickets", start, "🎫┃ticket-eröffnen", "Hilfe vom Team", Access.READ, true);
            EmbedBuilder intro = embed(options.ticketIntro());
            options.topics().stream().filter(t -> !t.hint().isBlank()).forEach(t -> intro.addField(t.label(), t.hint(), true));
            message("text:tickets", tickets, "tickets", intro, ActionRow.partitionOf(options.topics().stream()
                    .map(t -> Button.primary("ticket:open:" + DiscordLayout.plain(t.label()), t.label())).toList()));
            links.add(link("🎫", "Ticket", tickets));
        }
        if (options.life().questions().on()) {
            links.add(link("🤖", "Frag die KI", channel(QUESTIONS, start, DiscordQuestions.NAME, DiscordQuestions.TOPIC, Access.READ, true)));
        }
        news(split ? category("category:news", "📰 Neuigkeiten", Access.READ, true) : start);
        fun();
        Optional<VoiceChannel> afk = areas();
        teamOnly();
        // Zuletzt, denn die Knöpfe führen in die anderen Kanäle.
        message("text:welcome", welcome, "willkommen", embed(options.welcome()), ActionRow.partitionOf(links));
        if (style) {
            arrange();
            look.apply(guild, options, afk.orElse(null), log);
        }
        invite(rules);
        if (!skipped.isEmpty()) {
            log.accept("Diese Rechte hat der Bot selbst nicht, deshalb fehlen sie auch den Rollen: "
                    + String.join(", ", skipped.stream().map(DiscordRights::label).toList())
                    + ". Lade ihn über den Einladungslink noch einmal ein und starte „Gestaltung und Rechte anwenden“.");
        }
        log.accept("Fertig.");
    }

    private void roles() {
        for (String key : OWN_ROLES) {
            if (key.equals(BOT)) {
                own(options.role(key));
                continue;
            }
            if (key.equals(DiscordGrants.HEAD)) {
                // Auch beim bloßen Ergänzen, denn die Kanäle für das Team brauchen sie gleich.
                team();
                if (!options.rightRoles() && settings.object(guild.getIdLong(), key).isEmpty()) {
                    continue;
                }
            }
            roles.add(role(key, options.role(key), Set.of()));
            if (style && key.equals(DiscordGrants.HEAD)) {
                grants();
            }
            // Beim bloßen Ergänzen legt sie der nächste Abgleich an und sortiert sie gleich ein.
            if (style && key.equals("sep:game")) {
                ranks.players().forEach((rank, look) -> roles.add(role(rank, look, Set.of())));
            }
            if (key.equals(LEVELS_HEAD) && options.life().levels().on()) {
                DiscordBase.steps(options).forEach((step, look) -> roles.add(role(step, look, Set.of())));
            }
            if (key.equals("sep:picks")) {
                options.picks().forEach(p -> roles.add(role("role:" + p.key(), p, Set.of())));
            }
        }
    }

    /**
     * Legt fehlende Rollen für einzelne Rechte an und bringt vorhandene auf den Stand der Vorlage. Sind sie abgeschaltet, behalten
     * vorhandene nur ihren Platz, sonst rutschten sie unter die Spieler und wirkten nicht mehr.
     */
    private void grants() {
        List<String> missing = new ArrayList<>();
        DiscordGrants.all().forEach((key, permission) -> {
            Pick look = DiscordGrants.look(key);
            OptionalLong known = settings.object(guild.getIdLong(), key);
            Role role = known.isPresent() ? guild.getRoleById(known.getAsLong()) : null;
            if (role == null && !reset) {
                role = DiscordGrants.find(guild, key);
                if (role != null) {
                    settings.remember(guild.getIdLong(), key, role.getIdLong());
                }
            }
            // Beim Neuaufbau kennt die Bibliothek gelöschte Rollen des Bots noch kurz.
            boolean able = own.contains(Permission.ADMINISTRATOR) || own.contains(permission);
            if (role == null && !options.rightRoles()) {
                return;
            }
            if (role != null) {
                if (able && options.rightRoles()) {
                    restyle(role, look, false, Set.of(permission));
                }
            } else if (able && guild.getRoles().size() < DiscordAlliances.MAX_ROLES) {
                role = guild.createRole().setName(look.name()).setColor(look.color()).setHoisted(false).setPermissions(permission).complete();
                settings.remember(guild.getIdLong(), key, role.getIdLong());
                log.accept("Rolle " + look.name() + " angelegt");
            } else {
                missing.add(look.name());
                return;
            }
            roles.add(role);
        });
        if (!missing.isEmpty()) {
            log.accept("Nicht angelegt, weil dem Bot das Recht oder auf dem Server der Platz fehlt: " + names(missing));
        }
    }

    private void team() {
        int before = settings.objects(guild.getIdLong(), DiscordRanks.TEAM).size();
        ranks.team().forEach((rank, look) -> {
            String group = crew.group(rank);
            Role role = role(rank, look, rights(options.rights().getOrDefault(group, List.of())));
            roles.add(role);
            team.add(role);
            if (DiscordCrew.GROUPS.contains(group)) {
                staff.add(role);
            }
            if (crew.reads(rank)) {
                readers.add(role);
            }
        });
        if (settings.objects(guild.getIdLong(), DiscordRanks.TEAM).size() > before) {
            ranks.added();
        }
    }

    /** Legt sie nicht an, das macht {@link DiscordBase}, sobald der Bot es darf. */
    private void own(Pick look) {
        OptionalLong known = settings.object(guild.getIdLong(), BOT);
        Role role = known.isPresent() ? guild.getRoleById(known.getAsLong()) : null;
        if (role == null) {
            return;
        }
        if (style && guild.getSelfMember().hasPermission(Permission.ADMINISTRATOR) && guild.getSelfMember().canInteract(role)) {
            restyle(role, look, true, Set.of(Permission.ADMINISTRATOR));
        }
        roles.add(role);
    }

    private boolean known(String key) {
        return settings.object(guild.getIdLong(), key).isPresent();
    }

    /** Ganz oben: Adresse und Zahlen als Sprachkanäle, die niemand betreten kann. */
    private void glance() {
        if (!options.life().counters()) {
            return;
        }
        Category pulse = category("category:pulse", "📊 Auf einen Blick", Access.OPEN, false);
        url.ifPresent(address -> voice(DiscordPulse.DOMAIN, pulse, DiscordPulse.domain(address), Access.SHOW));
        DiscordPulse.COUNTERS.forEach(c -> {
            OptionalLong known = settings.object(guild.getIdLong(), c.key());
            VoiceChannel now = known.isPresent() ? guild.getVoiceChannelById(known.getAsLong()) : null;
            voice(c.key(), pulse, now == null ? c.label() : now.getName(), Access.SHOW);
        });
    }

    private void news(Category news) {
        channel(NEWS, news, "📢┃ankündigungen", "Neuigkeiten und Wartungen", Access.READ, true);
        channel(UPDATES, news, "🚀┃updates", "Neue Versionen und Änderungen", Access.READ, true);
        if (options.events()) {
            channel(EVENTS, news, "🎉┃events", "Wann im Spiel ein Event beginnt und endet", Access.READ, true);
        }
        if (options.globals()) {
            channel(GLOBALS, news, "🌍┃großschadenslagen", "Lagen, die alle Spieler gemeinsam abarbeiten", Access.READ, true);
        }
        if (options.ads()) {
            channel(ADS, news, "📣┃verbandswerbung", "Verbünde stellen sich vor und suchen Mitglieder", Access.READ, true);
        }
        if (options.tiktok().on() && options.tiktok().channel().isEmpty()) {
            channel(TIKTOK, news, "🎵┃tiktok", "Neue Videos, sobald sie online sind", Access.READ, true);
        }
        if (options.instagram().on() && options.instagram().channel().isEmpty()) {
            channel(INSTAGRAM, news, DiscordInstagram.NAME, DiscordInstagram.TOPIC, Access.READ, true);
        }
        if (options.life().creators()) {
            channel(CREATORS, news, DiscordCreators.NAME, DiscordCreators.TOPIC, Access.READ, true);
        }
        if (options.join().on()) {
            channel(JOINS, news, "🛬┃neu-dabei", "Wer gerade dazugekommen ist", Access.READ, true);
        }
    }

    /** Kanäle, in denen der Bot selbst etwas veranstaltet. */
    private void fun() {
        DiscordLife life = options.life();
        // Gewinnspiele startet das Team jederzeit, deshalb gibt es ihren Kanal immer.
        Category fun = category("category:fun", "🎮 Mitmachen", Access.READ, true);
        channel(GIVEAWAYS, fun, "🎁┃gewinnspiele", "Credits und Booster für dein Spielkonto", Access.READ, true);
        if (life.weeklyCode().on()) {
            channel(CODES, fun, WeeklyCodes.NAME, WeeklyCodes.TOPIC, Access.READ, true);
        }
        if (life.levels().on() || life.weekly()) {
            channel(HALL, fun, "🏆┃ruhmeshalle", "Wer aufgestiegen ist und die Besten der Woche", Access.READ, true);
        }
        if (life.quiz().on()) {
            channel(QUIZ, fun, "🧠┃quiz", "Jeden Tag eine Frage", Access.READ, true);
        }
        // Die Kanäle darin legt DiscordForum an, hier geht es nur um ihren Platz.
        settings.object(guild.getIdLong(), DiscordForum.CATEGORY).stream().mapToObj(guild::getCategoryById).filter(Objects::nonNull).forEach(categories::add);
    }

    private void rooms() {
        if (options.life().rooms().on()) {
            voice(ROOM_DOOR, category("category:rooms", "🎙️ Eigene Funkkreise", Access.OPEN, true), "➕ Kanal öffnen", Access.OPEN);
        }
    }

    private StandardGuildMessageChannel picks(Category start) {
        StandardGuildMessageChannel channel =
                channel("channel:roles", start, "🎭┃rollen", "Zeig, was dich interessiert", Access.READ, true);
        List<ActionRow> rows = new ArrayList<>();
        if (!options.roles().isEmpty()) {
            rows.addAll(ActionRow.partitionOf(options.picks().stream().map(p -> Button.secondary("role:" + p.key(), p.name())).toList()));
        }
        List<ActionRow> pings = ActionRow.partitionOf(PINGS.stream()
                .map(key -> Button.primary("role:" + key, DiscordTickets.cut(options.role(key).name(), Button.LABEL_MAX_LENGTH))).toList());
        // Mehr Reihen nimmt Discord je Nachricht nicht an, dann bekommen die Benachrichtigungen eine eigene.
        boolean split = rows.size() + pings.size() > Message.MAX_COMPONENT_COUNT;
        if (!split) {
            rows.addAll(pings);
            drop("text:pings", channel);
        }
        message("text:roles", channel, "rollen", embed(options.roleText()), rows);
        if (split) {
            message("text:pings", channel, null, embed("## Benachrichtigungen\nWähle, worüber wir dich informieren."), pings);
        }
        return channel;
    }

    /** @return der Sprachkanal für Abwesende */
    private Optional<VoiceChannel> areas() {
        Category talk = null;
        List<Section> sections = DiscordLayout.parse(options.layout()).sections();
        // Die eigenen Sprachkanäle stehen unter den Bereichen für alle und über denen des Teams.
        int open = (int) sections.stream().filter(s -> s.access() != Access.TEAM).count();
        if (open == 0) {
            rooms();
        }
        for (Section section : sections) {
            String area = DiscordLayout.plain(section.name());
            Category category = category("section:" + area, section.name(), section.access(), section.access() != Access.TEAM);
            for (DiscordLayout.Channel c : section.channels()) {
                String key = key(area, c);
                if (c.voice()) {
                    voice(key, category, c.name(), c.access());
                    talk = section.access() == Access.OPEN ? category : talk;
                } else {
                    channel(key, category, c.name(), c.topic(), c.access(), c.access() != Access.TEAM);
                }
            }
            if (section.access() != Access.TEAM && --open == 0) {
                rooms();
            }
        }
        return talk == null || !options.look().on() || options.look().afkMinutes() == 0 ? Optional.empty()
                : Optional.of(voice("voice:afk", talk, "💤 Abwesend", Access.OPEN));
    }

    static String key(String area, DiscordLayout.Channel channel) {
        return "free:" + area + "/" + DiscordLayout.plain(channel.name()) + (channel.voice() ? "/voice" : "");
    }

    /** Nur für das Team. Einen gleichnamigen Kanal übernimmt der Bot hier nie, er könnte offen sein. */
    private void teamOnly() {
        if (options.team()) {
            Category staffRoom = category(DiscordStaffRoom.AREA, DiscordStaffRoom.AREA_NAME, Access.TEAM, false);
            DiscordStaffRoom.PLACES.forEach(p -> {
                if (p.voice()) {
                    voice(p.key(), staffRoom, p.name(), Access.TEAM);
                } else {
                    channel(p.key(), staffRoom, p.name(), p.topic(), Access.TEAM, false);
                }
            });
        }
        if (options.tickets() || options.link().mirror()) {
            category(TICKETS, "🎫 Tickets", Access.DESK, false);
        }
        Category logs = category(LOG_AREA, "🗄️ Protokolle", Access.LOGS, false);
        if (options.tickets() || options.link().mirror()) {
            channel(TICKET_BOARD, logs, DiscordTicketBoard.NAME, DiscordTicketBoard.TOPIC, Access.LOGS, false);
        }
        channel(LOG, logs, "📁┃ticket-protokoll", "Neue und geschlossene Tickets mit Verlauf", Access.LOGS, false);
        channel(MOD_LOG, logs, "🛡️┃moderation", "Was die automatische Moderation und das Team getan haben", Access.LOGS, false);
        if (options.signups()) {
            if (settings.object(guild.getIdLong(), SIGNUPS).isEmpty()) {
                settings.startSignups();
            }
            channel(SIGNUPS, logs, "🆕┃registrierungen", "Wer sich im Spiel neu registriert hat", Access.LOGS, false);
        }
        if (options.feedback()) {
            channel(FEEDBACK, logs, FEEDBACK_NAME, FEEDBACK_TOPIC, Access.LOGS, false);
        }
    }

    private Set<Permission> rights(Collection<String> keys) {
        Set<Permission> wanted = DiscordRights.of(keys);
        Set<Permission> missing = EnumSet.copyOf(wanted);
        missing.removeAll(own);
        skipped.addAll(missing);
        wanted.removeAll(missing);
        return wanted;
    }

    private void everyone() {
        Set<Permission> wanted = rights(options.rights().getOrDefault(EVERYONE, List.of()));
        if (reset || !wanted.equals(guild.getPublicRole().getPermissions())) {
            guild.getPublicRole().getManager().setPermissions(wanted).complete();
            log.accept("Rechte für alle Mitglieder gesetzt");
        }
    }

    private boolean valid(String url) {
        if (url.isEmpty()) {
            return false;
        }
        try {
            Invite.resolve(guild.getJDA(), url.substring(url.lastIndexOf('/') + 1)).complete();
            return true;
        } catch (ErrorResponseException e) {
            return e.getErrorResponse() != ErrorResponse.UNKNOWN_INVITE;
        }
    }

    /** Dauerhafter Link, den das Spiel den Spielern zeigt. */
    private void invite(StandardGuildMessageChannel channel) {
        try {
            if (!reset && valid(settings.invite())) {
                return;
            }
            settings.saveInvite(null);
            settings.saveInvite(channel.createInvite().setMaxAge(0).setMaxUses(0).setUnique(false).complete().getUrl());
            log.accept("Einladung für das Spiel erstellt");
        } catch (RuntimeException e) {
            log.accept("Der Bot kann keine Einladung erstellen, im Spiel fehlt deshalb der Link zum Server");
        }
    }

    /** Neu Angelegtes steht schon richtig, nur Älteres muss umziehen. */
    private void arrange() {
        if (reset) {
            return;
        }
        try {
            List<Role> below = guild.getRoles().stream().filter(r -> !r.isPublicRole() && guild.getSelfMember().canInteract(r)).toList();
            List<Role> above = guild.getRoles().stream().filter(r -> !r.isPublicRole() && !below.contains(r)).toList();
            List<Role> wanted = new ArrayList<>(above);
            roles.stream().filter(r -> !above.contains(r)).forEach(wanted::add);
            below.stream().filter(r -> !wanted.contains(r)).forEach(wanted::add);
            if (!wanted.equals(guild.getRoles().stream().filter(r -> !r.isPublicRole()).toList())) {
                order(guild, wanted);
                log.accept("Rollen sortiert");
            }
            List<Category> now = guild.getCategories();
            List<Category> order = new ArrayList<>(categories);
            now.stream().filter(c -> !order.contains(c)).forEach(order::add);
            if (!order.equals(now)) {
                guild.modifyCategoryPositions().sortOrder(Comparator.comparingInt(order::indexOf)).complete();
                log.accept("Bereiche sortiert");
            }
            sort(guild.modifyTextChannelPositions(), "Kanäle sortiert");
            sort(guild.modifyVoiceChannelPositions(), "Sprachkanäle sortiert");
        } catch (RuntimeException e) {
            log.accept("Die Reihenfolge ließ sich nicht ändern: " + e.getMessage());
        }
    }

    /** Die Positionen gelten serverweit, zeigen sich aber nur innerhalb eines Bereichs. Fremde Kanäle behalten ihre Folge und stehen darunter. */
    private void sort(ChannelOrderAction action, String done) {
        List<GuildChannel> now = List.copyOf(action.getCurrentOrder());
        Map<Long, Integer> places = new HashMap<>();
        channels.forEach(c -> places.putIfAbsent(c.getIdLong(), places.size()));
        Comparator<GuildChannel> order = Comparator.comparingInt(c -> places.getOrDefault(c.getIdLong(), places.size() + now.indexOf(c)));
        if (!now.stream().sorted(order).toList().equals(now)) {
            action.sortOrder(order).complete();
            log.accept(done);
        }
    }

    private void renameKeys() {
        long id = guild.getIdLong();
        options.picks().forEach(p -> settings.rename(id, "role:" + p.name(), "role:" + p.key()));
        for (Section section : DiscordLayout.parse(options.layout()).sections()) {
            String area = DiscordLayout.plain(section.name());
            settings.rename(id, "section:" + section.name(), "section:" + area);
            section.channels().forEach(c -> settings.rename(id, "free:" + section.name() + "/" + c.name() + (c.voice() ? "/voice" : ""),
                    "free:" + area + "/" + DiscordLayout.plain(c.name()) + (c.voice() ? "/voice" : "")));
        }
    }

    private boolean mine(Role role) {
        return settings.object(guild.getIdLong(), BOT).orElse(0) == role.getIdLong();
    }

    /** Die Rechte, die dem Bot bleiben, wenn alle löschbaren Rollen weg sind. */
    private Set<Permission> lasting(boolean managedOnly) {
        long raw = guild.getPublicRole().getPermissionsRaw();
        for (Role role : guild.getSelfMember().getUnsortedRoles()) {
            raw |= role.isManaged() || mine(role) || !managedOnly ? role.getPermissionsRaw() : 0;
        }
        Set<Permission> rights = Permission.getPermissions(raw);
        return rights.contains(Permission.ADMINISTRATOR) ? EnumSet.allOf(Permission.class) : rights;
    }

    /** Prüft erst alles, damit der Server nicht halb gelöscht stehen bleibt. */
    private void clear() {
        if (guild.getFeatures().contains("COMMUNITY")) {
            throw new IllegalStateException("Es wurde nichts gelöscht. Auf Community-Servern schützt Discord einzelne Kanäle. Schalte in "
                    + "den Servereinstellungen die Community-Funktion ab und starte noch einmal.");
        }
        Set<Permission> lasting = lasting(true);
        if (!lasting.containsAll(NEEDED)) {
            throw new IllegalStateException("Es wurde nichts gelöscht. Der Bot hat einen Teil seiner Rechte aus Rollen, die er dabei löscht. "
                    + "Lade ihn über den Einladungslink noch einmal ein und starte dann neu.");
        }
        List<GuildChannel> channels = guild.getChannels().stream().sorted(Comparator.comparing(c -> c instanceof Category)).toList();
        List<String> closed = channels.stream().filter(c -> !guild.getSelfMember().hasPermission(c, Permission.VIEW_CHANNEL,
                Permission.MANAGE_CHANNEL, Permission.VOICE_CONNECT)).map(GuildChannel::getName).toList();
        if (!closed.isEmpty()) {
            throw new IllegalStateException("Es wurde nichts gelöscht. Der Bot kommt an diese Kanäle nicht heran: " + names(closed)
                    + ". Gib der Rolle des Bots in Discord vorübergehend das Recht „Administrator“ und starte noch einmal.");
        }
        OptionalLong crest = settings.object(guild.getIdLong(), BOT);
        // Rollen anderer Bots und die Booster-Rolle verwaltet Discord selbst. Die eigene behält der Bot, sonst verlöre er unterwegs Rechte.
        List<Role> roles = guild.getRoles().stream().filter(r -> !r.isPublicRole() && !r.isManaged() && !mine(r)).toList();
        List<String> above = roles.stream().filter(r -> !guild.getSelfMember().canInteract(r)).map(Role::getName).toList();
        if (!above.isEmpty()) {
            throw new IllegalStateException("Es wurde nichts gelöscht. Diese Rollen stehen über der des Bots: " + names(above)
                    + ". Ziehe die Rolle des Bots in den Servereinstellungen unter „Rollen“ ganz nach oben und starte noch einmal.");
        }
        Set<Long> deleted = new HashSet<>();
        try {
            log.accept("Lösche " + channels.size() + " Kanäle und Bereiche");
            channels.forEach(c -> delete(c.delete(), c, deleted));
            // Was währenddessen noch entstanden ist, zum Beispiel ein Ticket.
            guild.getChannels().stream().filter(c -> !deleted.contains(c.getIdLong())).toList()
                    .forEach(c -> delete(c.delete(), c, deleted));
            log.accept("Lösche " + roles.size() + " Rollen");
            roles.forEach(r -> delete(r.delete(), r, deleted));
        } catch (ErrorResponseException e) {
            throw new IllegalStateException("Discord hat abgebrochen: " + e.getMeaning() + ". Gelöscht sind bisher " + deleted.size()
                    + " Kanäle und Rollen, starte einfach noch einmal."
                    + (guild.getRequiredMFALevel() == Guild.MFALevel.TWO_FACTOR_AUTH ? " Der Server verlangt für die Moderation die "
                    + "Zwei-Faktor-Anmeldung, sie muss am Discord-Konto eingeschaltet sein, dem der Bot gehört." : ""));
        }
        own = lasting;
        settings.forget(guild.getIdLong());
        crest.ifPresent(id -> settings.remember(guild.getIdLong(), BOT, id));
        log.accept("Der Server ist leer, jetzt beginnt der Aufbau");
    }

    private static String names(List<String> names) {
        return String.join(", ", names.subList(0, Math.min(10, names.size()))) + (names.size() > 10 ? " und weitere" : "");
    }

    private void delete(AuditableRestAction<Void> action, ISnowflake what, Set<Long> deleted) {
        try {
            action.reason("Server neu aufgebaut").complete();
        } catch (ErrorResponseException e) {
            // Schon weg, zum Beispiel weil jemand gleichzeitig aufräumt.
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_CHANNEL && e.getErrorResponse() != ErrorResponse.UNKNOWN_ROLE) {
                throw e;
            }
        }
        deleted.add(what.getIdLong());
        settings.gone(guild.getIdLong(), what.getIdLong());
    }

    private EmbedBuilder embed(String text) {
        return DiscordEmbeds.text(guild.getJDA().getSelfUser(), options.rgb(), text);
    }

    private static Button link(String emoji, String label, GuildChannel channel) {
        return Button.link("https://discord.com/channels/" + channel.getGuild().getId() + "/" + channel.getId(), label)
                .withEmoji(Emoji.fromUnicode(emoji));
    }

    private Role role(String key, Pick look, Set<Permission> permissions) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        Role role = known.isPresent() ? guild.getRoleById(known.getAsLong()) : null;
        // Nach dem Leeren kennt die Bibliothek Gelöschtes noch kurz, deshalb übernimmt der Bot dann nichts.
        if (role == null && !reset) {
            List<Role> same = guild.getRolesByName(look.name(), true);
            if (!key.startsWith(DiscordRanks.TEAM)) {
                // Was schon einen anderen Zweck hat, bleibt dabei.
                Collection<Long> taken = settings.objects(guild.getIdLong(), "").values();
                role = same.stream().filter(r -> !r.isManaged() && !taken.contains(r.getIdLong()) && guild.getSelfMember().canInteract(r) && harmless(r, settings))
                        .findFirst().orElse(null);
            } else if (!same.isEmpty()) {
                // Wer sie hat, sähe sonst ungefragt alle Tickets.
                log.accept("Eine Rolle „" + look.name() + "“ gab es schon, sie bleibt unberührt. Tickets sieht nur die neue");
            }
        }
        boolean hoisted = DiscordRanks.isRank(key);
        if (role == null) {
            role = guild.createRole().setName(look.name()).setColor(look.color()).setHoisted(hoisted)
                    .setPermissions(permissions).complete();
            log.accept("Rolle " + look.name() + " angelegt");
        } else if (style && !reset) {
            restyle(role, look, hoisted, permissions);
        }
        settings.remember(guild.getIdLong(), key, role.getIdLong());
        return role;
    }

    private void restyle(Role role, Pick look, boolean hoisted, Set<Permission> permissions) {
        if (DiscordRanks.same(role, look)
                && role.isHoisted() == hoisted && role.getPermissions().equals(permissions)) {
            return;
        }
        if (!guild.getSelfMember().canInteract(role)) {
            log.accept("Die Rolle " + role.getName() + " steht über der des Bots und bleibt, wie sie ist");
            return;
        }
        role.getManager().setName(look.name()).setColor(look.color()).setHoisted(hoisted).setPermissions(permissions).complete();
        log.accept("Rolle " + look.name() + " angepasst");
    }

    static void order(Guild guild, List<Role> wanted) {
        // Mit false beginnt die Liste bei der höchsten Rolle.
        guild.modifyRolePositions(false).sortOrder(Comparator.comparingInt(wanted::indexOf)).complete();
        // Die neue Reihenfolge meldet Discord erst danach. Wer vorher weitersortiert, geht noch von der alten aus und wirft alles durcheinander.
        Instant end = Instant.now().plusSeconds(5);
        while (!arrived(guild, wanted) && Instant.now().isBefore(end)) {
            LockSupport.parkNanos(20_000_000);
        }
    }

    private static boolean arrived(Guild guild, List<Role> wanted) {
        try {
            return guild.getRoles().stream().filter(r -> !r.isPublicRole()).toList().equals(wanted);
        } catch (IllegalArgumentException e) {
            // Die Bibliothek sortiert beim Lesen. Treffen dabei gerade neue Plätze ein, gibt sie auf.
            return false;
        }
    }

    /** Ohne Rechte auf dem Server und in Kanälen, also gefahrlos für jeden. */
    static boolean harmless(Role role, DiscordSettings settings) {
        Guild guild = role.getGuild();
        return role.getPermissionsRaw() == 0
                && !settings.objects(guild.getIdLong(), DiscordRanks.TEAM).containsValue(role.getIdLong())
                && guild.getChannels().stream().filter(IPermissionContainer.class::isInstance)
                        .map(c -> ((IPermissionContainer) c).getPermissionOverride(role))
                        .noneMatch(o -> o != null && o.getAllowedRaw() != 0);
    }

    /** Zieht die Rechte vorhandener Kanäle nach, zum Beispiel wenn ein Bereich nachträglich nur dem Team gehören soll. */
    private void protect(IPermissionContainer channel, String name, Access access) {
        if (style) {
            enforce(channel, name, access);
            return;
        }
        PermissionOverride everyone = channel.getPermissionOverride(guild.getPublicRole());
        Set<Permission> denied = everyone == null ? Set.of() : everyone.getDenied();
        if (access == Access.OPEN) {
            if (denied.contains(Permission.VIEW_CHANNEL)) {
                log.accept(name + " bleibt nur für das Team sichtbar. Freigeben kannst du es in Discord");
            }
            return;
        }
        Set<Permission> wanted = closed(access);
        if (denied.containsAll(wanted)) {
            return;
        }
        channel.upsertPermissionOverride(guild.getSelfMember()).grant(allowed()).complete();
        staff(access).forEach(role -> channel.upsertPermissionOverride(role).grant(allowed()).complete());
        channel.upsertPermissionOverride(guild.getPublicRole()).deny(wanted).complete();
        log.accept(name + (access.hidden() ? " ist jetzt nur für das Team sichtbar" : access == Access.SHOW ? " zeigt jetzt nur noch eine Zahl"
                : " kann jetzt nur das Team beschreiben"));
    }

    /** Setzt die Rechte eines Kanals genau so, wie der Bot ihn neu anlegen würde. */
    private void enforce(IPermissionContainer channel, String name, Access access) {
        Map<IPermissionHolder, List<Set<Permission>>> wanted = access == Access.OPEN ? Map.of() : overrides(access);
        boolean same = channel.getPermissionOverrides().size() == wanted.size() && wanted.entrySet().stream().allMatch(e -> {
            PermissionOverride now = channel.getPermissionOverride(e.getKey());
            return now != null && now.getAllowed().equals(e.getValue().get(0)) && now.getDenied().equals(e.getValue().get(1));
        });
        if (same) {
            return;
        }
        // Erst den Zugang des Bots, sonst sperrt er sich aus. Beim Öffnen fällt umgekehrt zuerst die Sperre und zuletzt sein Zugang.
        wanted.forEach((holder, rights) -> channel.upsertPermissionOverride(holder)
                .setPermissions(rights.get(0), rights.get(1)).complete());
        channel.getPermissionOverrides().stream().filter(o -> wanted.keySet().stream().noneMatch(h -> h.getIdLong() == o.getIdLong()))
                .sorted(Comparator.comparingInt(o -> o.getIdLong() == guild.getPublicRole().getIdLong() ? 0
                        : o.getIdLong() == guild.getSelfMember().getIdLong() ? 2 : 1)).toList().forEach(o -> o.delete().complete());
        log.accept("Rechte für " + name + " gesetzt");
    }

    private Map<IPermissionHolder, List<Set<Permission>>> overrides(Access access) {
        Map<IPermissionHolder, List<Set<Permission>>> result = new LinkedHashMap<>();
        result.put(guild.getSelfMember(), List.of(allowed(), Set.of()));
        staff(access).forEach(role -> result.put(role, List.of(allowed(), Set.of())));
        result.put(guild.getPublicRole(), List.of(Set.of(), closed(access)));
        return result;
    }

    private List<Role> staff(Access access) {
        return access == Access.TEAM ? team : access == Access.LOGS ? readers : staff;
    }

    private static Set<Permission> closed(Access access) {
        return access.hidden() ? SEE : access == Access.SHOW ? EnumSet.of(Permission.VOICE_CONNECT) : WRITE;
    }

    private Category category(String key, String plain, Access access, boolean adopt) {
        String name = options.category(plain);
        OptionalLong known = settings.object(guild.getIdLong(), key);
        Category category = known.isPresent() ? guild.getCategoryById(known.getAsLong()) : null;
        if (category == null && adopt && !reset) {
            // Was zu einem anderen Bereich der Anordnung gehört oder in diesem Lauf schon vergeben ist, bleibt dort.
            Set<Long> taken = categories.stream().map(Category::getIdLong).collect(Collectors.toSet());
            Map<String, Long> sections = settings.objects(guild.getIdLong(), "section:");
            DiscordLayout.parse(options.layout()).sections().stream().map(s -> sections.get("section:" + DiscordLayout.plain(s.name())))
                    .filter(Objects::nonNull).forEach(taken::add);
            category = guild.getCategories().stream().filter(c -> DiscordLayout.alike(c.getName(), plain))
                    .filter(c -> !taken.contains(c.getIdLong())).findFirst().orElse(null);
        }
        if (category == null) {
            category = restrict(guild.createCategory(name), access).complete();
            log.accept("Bereich " + name + " angelegt");
        } else {
            if (style && !category.getName().equals(name)) {
                category.getManager().setName(name).complete();
                log.accept("Bereich " + name + " umbenannt");
            }
            protect(category, "Bereich " + name, access);
        }
        categories.add(category);
        settings.remember(guild.getIdLong(), key, category.getIdLong());
        return category;
    }

    private StandardGuildMessageChannel channel(String key, Category category, String name, String topic, Access access, boolean adopt) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        StandardGuildMessageChannel channel = known.isPresent()
                ? guild.getChannelById(StandardGuildMessageChannel.class, known.getAsLong()) : null;
        if (channel == null && adopt && !reset) {
            channel = category.getTextChannels().stream().filter(c -> same(c, name)).findFirst().orElse(null);
        }
        if (channel == null) {
            channel = restrict(guild.createTextChannel(name, category).setTopic(topic), access).complete();
            log.accept("Kanal " + name + " angelegt");
        } else {
            if (style) {
                restyle(channel, category, name, topic);
            }
            protect(channel, "Kanal " + name, access);
        }
        channels.add(channel);
        settings.remember(guild.getIdLong(), key, channel.getIdLong());
        return channel;
    }

    private void restyle(StandardGuildMessageChannel channel, Category category, String name, String topic) {
        String wanted = DiscordLayout.normal(name);
        boolean moved = channel.getParentCategoryIdLong() != category.getIdLong();
        if (channel.getName().equals(wanted) && topic.equals(Objects.requireNonNullElse(channel.getTopic(), "")) && !moved) {
            return;
        }
        channel.getManager().setName(wanted).setTopic(topic).setParent(category).complete();
        log.accept("Kanal " + name + " angepasst");
    }

    private VoiceChannel voice(String key, Category category, String name, Access access) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        VoiceChannel channel = known.isPresent() ? guild.getVoiceChannelById(known.getAsLong()) : null;
        if (channel == null && !access.hidden() && !reset) {
            channel = category.getVoiceChannels().stream().filter(c -> c.getName().equalsIgnoreCase(name)).findFirst().orElse(null);
        }
        if (channel == null) {
            channel = restrict(guild.createVoiceChannel(name, category), access).complete();
            log.accept("Sprachkanal " + name + " angelegt");
        } else {
            if (style && !channel.getName().equals(name)) {
                channel.getManager().setName(name).complete();
            }
            protect(channel, "Sprachkanal " + name, access);
        }
        channels.add(channel);
        settings.remember(guild.getIdLong(), key, channel.getIdLong());
        return channel;
    }

    private static boolean same(GuildChannel channel, String name) {
        return DiscordLayout.normal(DiscordLayout.plain(channel.getName())).equals(DiscordLayout.normal(DiscordLayout.plain(name)));
    }

    private <T extends GuildChannel> ChannelAction<T> restrict(ChannelAction<T> action, Access access) {
        if (access == Access.OPEN) {
            return action;
        }
        overrides(access).forEach((holder, rights) -> action.addPermissionOverride(holder, rights.get(0), rights.get(1)));
        return action;
    }

    static Set<Permission> allowed() {
        Set<Permission> allowed = EnumSet.copyOf(TALK);
        allowed.add(Permission.VOICE_CONNECT);
        return allowed;
    }

    /** Schreibt den Text oder ändert die eigene frühere Nachricht. */
    /** Löscht eine Nachricht, die es nicht mehr braucht. */
    private void drop(String key, StandardGuildMessageChannel channel) {
        settings.object(guild.getIdLong(), key).ifPresent(id -> {
            channel.deleteMessageById(id).queue(done -> { }, failed -> { });
            settings.forget(guild.getIdLong(), key);
        });
    }

    /** @param image Titelbild, {@code null} für keines */
    private void message(String key, StandardGuildMessageChannel channel, String image, EmbedBuilder embed, List<ActionRow> rows) {
        MessageCreateBuilder builder = new MessageCreateBuilder().setAllowedMentions(Set.of()).setComponents(rows);
        if (image != null && options.images()) {
            builder.setFiles(FileUpload.fromData(DiscordLook.image(image), image + ".png"));
            builder.addEmbeds(new EmbedBuilder().setColor(options.rgb()).setImage("attachment://" + image + ".png").build());
        }
        MessageCreateData data = builder.addEmbeds(embed.build()).build();
        OptionalLong known = settings.object(guild.getIdLong(), key);
        if (known.isPresent()) {
            try {
                channel.editMessageById(known.getAsLong(),
                        MessageEditBuilder.fromCreateData(data).setContent("").setReplace(true).build()).complete();
                return;
            } catch (ErrorResponseException e) {
                // Gelöscht oder in einem inzwischen neu angelegten Kanal: neu schreiben.
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE && e.getErrorResponse() != ErrorResponse.UNKNOWN_CHANNEL) {
                    throw e;
                }
            }
        }
        Message sent = channel.sendMessage(data).complete();
        settings.remember(guild.getIdLong(), key, sent.getIdLong());
    }
}
