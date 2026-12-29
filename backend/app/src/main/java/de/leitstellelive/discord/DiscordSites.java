package de.leitstellelive.discord;

import de.leitstellelive.site.Subsites;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;

/** Hält im Kanal für Links alle Adressen rund um das Spiel aktuell. Was nicht erreichbar oder geschlossen ist, steht nicht darin. */
@Component
@ConditionalOnWebApplication
class DiscordSites {

    static final String NAME = "🌐┃alle-links";
    static final String TOPIC = "Das Spiel und alle seine Seiten auf einen Blick";
    private static final String TEXT = "text:sites";
    private static final Duration PAUSE = Duration.ofMinutes(1);
    /** Gleich nach dem Start prüft der Server seine Adressen noch, ihre Links verschwänden sonst kurz. */
    private static final Duration WARM_UP = Duration.ofMinutes(2);
    private static final Map<String, List<String>> SITES = Map.of(
            Subsites.NEWS, List.of("📰 News", "Updates, Events und Ankündigungen"),
            Subsites.FORUM, List.of("💬 Forum", "Fragen, Ideen und Austausch, verbunden mit dem Forum hier auf Discord"),
            Subsites.WIKI, List.of("📖 Wiki", "Alle Fahrzeuge, Gebäude, Lehrgänge und Einsätze mit Preisen und Anleitungen"),
            Subsites.DONATION, List.of("❤️ Spenden", "Den Betrieb freiwillig unterstützen, ohne Vorteile im Spiel"));
    private static final List<String> ORDER = List.of(Subsites.NEWS, Subsites.FORUM, Subsites.WIKI, Subsites.DONATION);

    private final DiscordSettings settings;
    private final DiscordNotices notices;
    private final GameAddress address;
    private final Subsites sites;
    private final DiscordInstagram instagram;
    private volatile Instant next = Instant.now().plus(WARM_UP);
    /** Was zuletzt geschrieben wurde, damit Unverändertes nicht noch einmal hinausgeht. */
    private volatile String shown = "";

    DiscordSites(DiscordSettings settings, DiscordNotices notices, GameAddress address, Subsites sites, DiscordInstagram instagram) {
        this.settings = settings;
        this.notices = notices;
        this.address = address;
        this.sites = sites;
        this.instagram = instagram;
    }

    void tick(Guild guild) {
        if (!settings.options().life().sites().on() || Instant.now().isBefore(next)) {
            return;
        }
        next = Instant.now().plus(PAUSE);
        List<DiscordLife.Site> links = links();
        if (links.isEmpty()) {
            return;
        }
        StandardGuildMessageChannel channel = notices.channel(guild, DiscordSetup.SITES, NAME, TOPIC, List.of("category:start"), "channel:rules");
        if (channel == null || !channel.canTalk()) {
            return;
        }
        // Einmal in der Stunde auf jeden Fall, damit eine von Hand gelöschte Nachricht zurückkommt.
        String now = Instant.now().truncatedTo(ChronoUnit.HOURS) + channel.getId() + links + settings.options().rgb();
        if (now.equals(shown)) {
            return;
        }
        String text = links.stream().map(l -> "**[" + l.label() + "](" + l.url() + ")**" + (l.hint().isEmpty() ? "" : "\n" + l.hint())).collect(Collectors.joining("\n\n"));
        notices.write(channel, TEXT, DiscordEmbeds.of(channel.getJDA().getSelfUser(), settings.options().rgb()).setTitle("🌐 Alle Links zum Spiel").setDescription(text),
                ActionRow.partitionOf(links.stream().map(l -> Button.link(l.url(), l.label())).toList()));
        shown = now;
    }

    private List<DiscordLife.Site> links() {
        List<DiscordLife.Site> links = new ArrayList<>();
        address.known().ifPresent(url -> links.add(new DiscordLife.Site("🚨 Zum Spiel", url, "Direkt im Browser spielen, am PC, Tablet und Handy")));
        ORDER.forEach(key -> sites.linked(key).ifPresent(url -> links.add(new DiscordLife.Site(SITES.get(key).get(0), url, SITES.get(key).get(1)))));
        DiscordSettings.TikTok tiktok = settings.options().tiktok();
        List<DiscordLife.Site> own = settings.options().life().sites().links();
        if (tiktok.on() && !tiktok.account().isBlank()) {
            profile(links, own, new DiscordLife.Site("🎵 TikTok", "https://www.tiktok.com/@" + tiktok.account(), "Videos zum Spiel und zu allem Neuen"));
        }
        if (settings.options().instagram().on()) {
            instagram.account().ifPresent(name -> profile(links, own, new DiscordLife.Site("📸 Instagram", "https://www.instagram.com/" + name + "/", "Beiträge, Reels und Storys zum Spiel")));
        }
        links.addAll(own);
        return links;
    }

    /** Steht dieselbe Seite schon in den eigenen Links, gilt deren Beschriftung. */
    private static void profile(List<DiscordLife.Site> links, List<DiscordLife.Site> own, DiscordLife.Site site) {
        String url = site.url().replaceAll("/$", "");
        if (own.stream().noneMatch(l -> l.url().replaceAll("/$", "").equalsIgnoreCase(url))) {
            links.add(site);
        }
    }
}
