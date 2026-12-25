package de.leitstellelive.discord;

import de.leitstellelive.discord.DiscordSettings.Guard;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Erkennt Verstöße in einzelnen Nachrichten und im Tempo eines Mitglieds. Kennt weder Discord noch die Datenbank. */
final class DiscordGuard {

    /** @param mentions erwähnte Mitglieder und Rollen */
    record Sent(long id, long channel, long user, String text, int mentions, Instant at) {
    }

    /** @param messages Nachrichten, die verschwinden sollen */
    record Verdict(String reason, List<Sent> messages) {
    }

    private static final Pattern INVITE = Pattern.compile("(?i)\\b(?:discord(?:app)?\\.(?:gg|com/invite)|dsc\\.gg|discord\\.me)/[\\w-]+");
    private static final Pattern LINK = Pattern.compile("(?i)\\bhttps?://(?:[^\\s/@]*@)?([^\\s/:?#>)]+)");
    /** Kurze Ausrufe wie „OK“ oder „RTW“ sind kein Geschrei. */
    private static final int CAPS_FROM = 12;
    private static final Duration REPEATS_WITHIN = Duration.ofMinutes(2);
    private static final int MAX_USERS = 5000;

    private final Map<Long, Deque<Sent>> recent = new HashMap<>();

    /** @param badWord prüft auf gesperrte Wörter */
    synchronized Optional<Verdict> check(Guard rules, Sent sent, boolean edited, Predicate<String> badWord) {
        Optional<String> reason = content(rules, sent, badWord);
        if (reason.isPresent()) {
            return Optional.of(new Verdict(reason.get(), List.of(sent)));
        }
        return edited ? Optional.empty() : pace(rules, sent);
    }

    private static Optional<String> content(Guard rules, Sent sent, Predicate<String> badWord) {
        String text = sent.text;
        if (rules.invites() && INVITE.matcher(text).find()) {
            return Optional.of("Einladung zu einem anderen Server");
        }
        if (rules.links() && foreignLink(text, rules.domains())) {
            return Optional.of("Link auf eine nicht freigegebene Seite");
        }
        if (badWord.test(text)) {
            return Optional.of("Gesperrtes Wort");
        }
        if (rules.mentions() > 0 && sent.mentions >= rules.mentions()) {
            return Optional.of("Zu viele Erwähnungen");
        }
        return rules.caps() > 0 && shouting(text, rules.caps()) ? Optional.of("Fast nur Großbuchstaben") : Optional.empty();
    }

    static boolean invites(String text) {
        return INVITE.matcher(text).find();
    }

    private static boolean foreignLink(String text, List<String> domains) {
        Matcher links = LINK.matcher(text);
        while (links.find()) {
            String host = links.group(1).toLowerCase(Locale.ROOT);
            if (domains.stream().noneMatch(d -> host.equals(d) || host.endsWith("." + d))) {
                return true;
            }
        }
        return false;
    }

    private static boolean shouting(String text, int percent) {
        long letters = text.codePoints().filter(Character::isLetter).count();
        return letters >= CAPS_FROM && text.codePoints().filter(Character::isUpperCase).count() * 100 >= letters * percent;
    }

    private Optional<Verdict> pace(Guard rules, Sent sent) {
        if (recent.size() > MAX_USERS) {
            recent.values().removeIf(q -> q.peekLast().at.isBefore(sent.at.minus(REPEATS_WITHIN)));
        }
        Deque<Sent> own = recent.computeIfAbsent(sent.user, k -> new ArrayDeque<>());
        own.addLast(sent);
        while (own.peekFirst().at.isBefore(sent.at.minus(REPEATS_WITHIN))) {
            own.removeFirst();
        }
        List<Sent> fast = own.stream().filter(s -> !s.at.isBefore(sent.at.minusSeconds(rules.seconds()))).toList();
        if (rules.messages() > 0 && fast.size() >= rules.messages()) {
            recent.remove(sent.user);
            return Optional.of(new Verdict("Zu viele Nachrichten in kurzer Zeit", fast));
        }
        String text = normal(sent.text);
        List<Sent> same = text.isEmpty() ? List.of() : own.stream().filter(s -> normal(s.text).equals(text)).toList();
        if (rules.repeats() > 0 && same.size() >= rules.repeats()) {
            recent.remove(sent.user);
            return Optional.of(new Verdict("Mehrmals derselbe Text", same));
        }
        return Optional.empty();
    }

    private static String normal(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }
}
