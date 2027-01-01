package de.leitstellelive.discord;

import de.leitstellelive.support.TicketHelper;
import de.leitstellelive.support.TicketHelper.Line;
import de.leitstellelive.support.TicketHelper.Reply;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Die KI in Tickets, die es nur auf Discord gibt, weil das Mitglied kein Konto verknüpft hat. In allen anderen antwortet sie im Spiel, und der
 * Abgleich bringt die Antwort hierher.
 */
@Component
class DiscordTicketHelp {

    static final String FOOTER = "Antwort einer KI, sie kann sich irren. Das Team liest mit und übernimmt.";
    private static final Logger LOG = LoggerFactory.getLogger(DiscordTicketHelp.class);
    /** Oft kommen mehrere kurze Nachrichten hintereinander, die liest sie zusammen. */
    private static final int PAUSE_MS = 3000;
    private static final int HISTORY = 60;

    private final DiscordTickets tickets;
    private final DiscordModeration moderation;
    private final DiscordSettings settings;
    private final TicketHelper helper;
    /** Kanäle, in denen gleich eine Antwort entsteht. */
    private final Set<Long> waiting = ConcurrentHashMap.newKeySet();
    /** Letzte Nachricht des Mitglieds je Kanal. Kam inzwischen eine neuere, passt die Antwort nicht mehr. */
    private final Map<Long, Long> latest = new ConcurrentHashMap<>();
    private final ScheduledExecutorService worker = Executors.newScheduledThreadPool(2, r -> {
        Thread thread = new Thread(r, "discord-ticket-ki");
        thread.setDaemon(true);
        return thread;
    });

    DiscordTicketHelp(DiscordTickets tickets, DiscordModeration moderation, DiscordSettings settings, TicketHelper helper) {
        this.tickets = tickets;
        this.moderation = moderation;
        this.settings = settings;
        this.helper = helper;
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    /** Das Mitglied hat gerade ein Ticket eröffnet, seine Beschreibung steht schon im Kanal. */
    void opened(Guild guild, long member) {
        if (helper.active()) {
            tickets.fresh(guild.getIdLong(), member).map(guild::getTextChannelById).ifPresent(channel -> soon(channel, true));
        }
    }

    /** @param readable ob Discord dem Bot den Text fremder Nachrichten überhaupt gibt */
    void received(Message message, boolean readable) {
        if (!(message.getChannel() instanceof TextChannel channel)) {
            return;
        }
        DiscordTickets.Unclaimed ticket = tickets.unclaimed(channel.getIdLong()).orElse(null);
        if (ticket == null) {
            return;
        }
        if (message.getAuthor().getIdLong() != ticket.userId()) {
            if (tickets.isStaff(message.getMember())) {
                // Wer aus dem Team schreibt, hat übernommen, auch ohne den Knopf.
                tickets.silence(channel.getIdLong());
            }
            return;
        }
        latest.put(channel.getIdLong(), message.getIdLong());
        if (readable && helper.active() && !message.getContentDisplay().isBlank()) {
            soon(channel, readable);
        }
    }

    void forget(long channel) {
        latest.remove(channel);
    }

    private void soon(TextChannel channel, boolean readable) {
        long id = channel.getIdLong();
        if (!waiting.add(id)) {
            return;
        }
        try {
            worker.schedule(() -> {
                waiting.remove(id);
                try {
                    answer(channel, readable);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    LOG.warn("KI-Antwort im Discord-Ticket nicht möglich", e);
                }
            }, PAUSE_MS, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            waiting.remove(id);
        }
    }

    private void answer(TextChannel channel, boolean readable) throws Exception {
        long id = channel.getIdLong();
        DiscordTickets.Unclaimed ticket = tickets.unclaimed(id).orElse(null);
        if (ticket == null || ticket.answers() >= helper.most()) {
            return;
        }
        Long before = latest.get(id);
        List<Line> lines = lines(channel, ticket.userId());
        if (lines.isEmpty() || lines.get(lines.size() - 1).ai()) {
            return;
        }
        channel.sendTyping().queue(null, e -> LOG.debug("Tippen nicht angezeigt: {}", e.getMessage()));
        Optional<Reply> found = helper.ask("discord-" + ticket.userId(), true, ticket.topic(), ticket.subject(), lines).filter(r -> moderation.decent(r.text()));
        if (found.isEmpty() || !Objects.equals(before, latest.get(id)) || !tickets.answered(id, found.get().team())) {
            return;
        }
        Reply reply = found.get();
        channel.sendMessageEmbeds(new EmbedBuilder().setColor(settings.options().rgb()).setAuthor("🤖 KI-Hilfe").setDescription(reply.text())
                .setFooter(FOOTER).setTimestamp(Instant.now()).build()).setAllowedMentions(Set.of()).complete();
        if (reply.solved()) {
            String problem = tickets.close(channel.getGuild().getSelfMember(), channel, reply.text(), readable);
            if (problem != null) {
                LOG.warn("Gelöstes Ticket nicht geschlossen: {}", problem);
            }
        }
    }

    /** Namen erwähnter Mitglieder gehen den Anbieter der KI nichts an. */
    private static String withoutNames(Message message) {
        return renamed(message, name -> "jemand");
    }

    /** Text mit geänderten Namen in Erwähnungen. Lange Namen zuerst, sonst bliebe von „Max M“ hinter „Max“ ein Rest stehen. */
    static String renamed(Message message, UnaryOperator<String> rename) {
        String text = message.getContentDisplay();
        List<String> names = message.getMentions().getMembers().stream().map(Member::getEffectiveName).sorted(Comparator.comparingInt(String::length).reversed()).toList();
        for (String name : names) {
            text = text.replace("@" + name, "@" + rename.apply(name));
        }
        return text;
    }

    /** Beschreibung aus dem Formular, danach alles, was das Mitglied und die KI geschrieben haben. */
    private static List<Line> lines(TextChannel channel, long owner) {
        List<Message> messages = new ArrayList<>(channel.getHistory().retrievePast(HISTORY).complete());
        Collections.reverse(messages);
        long self = channel.getJDA().getSelfUser().getIdLong();
        List<Line> result = new ArrayList<>();
        for (Message message : messages) {
            if (message.getAuthor().getIdLong() == owner && !message.getContentDisplay().isBlank()) {
                result.add(new Line(false, withoutNames(message)));
            } else if (message.getAuthor().getIdLong() == self) {
                for (MessageEmbed embed : message.getEmbeds()) {
                    boolean ai = embed.getFooter() != null && FOOTER.equals(embed.getFooter().getText());
                    boolean form = embed.getFields().stream().anyMatch(f -> DiscordTickets.NUMBER.equals(f.getName()));
                    if ((ai || form) && embed.getDescription() != null) {
                        result.add(new Line(ai, DiscordIcons.plain(embed.getDescription())));
                    }
                }
            }
        }
        return result;
    }
}
