package de.leitstellelive.discord;

import de.leitstellelive.wiki.Wiki.Entry;
import de.leitstellelive.wiki.Wiki.Page;
import de.leitstellelive.wiki.WikiReader;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.interactions.commands.Command;
import org.springframework.stereotype.Component;

/** Nachschlagen im Wiki direkt auf Discord. */
@Component
class DiscordWiki {

    private static final int CHOICES = 20;
    private static final int FACTS = 9;
    private static final int LINES = 15;
    private static final int LONGEST_FIELD = 1000;

    private final WikiReader wiki;

    DiscordWiki(WikiReader wiki) {
        this.wiki = wiki;
    }

    boolean open() {
        return wiki.options().open();
    }

    /** Vorschläge beim Tippen, aus jedem Bereich die besten zuerst. */
    List<Command.Choice> choices(String text) {
        List<WikiReader.Hits> hits = open() ? wiki.search(text) : List.of();
        return IntStream.range(0, 8).boxed().flatMap(i -> hits.stream().filter(h -> h.entries().size() > i).map(h -> {
            Entry entry = h.entries().get(i);
            return new Command.Choice(cut(entry.title() + (entry.name().isEmpty() ? "" : ", " + entry.name()) + " (" + h.title() + ")", 100), entry.path());
        })).filter(c -> c.getAsString().length() <= 100).limit(CHOICES).toList();
    }

    /** @param wanted Pfad aus den Vorschlägen oder freier Text, @return ob es dazu etwas gibt */
    boolean show(EmbedBuilder embed, String wanted) {
        Optional<Page> found = page(wanted);
        if (found.isEmpty()) {
            return false;
        }
        Page page = found.get();
        embed.setTitle(cut("📖 " + page.title(), 250), wiki.link(page.path()).orElse(null));
        embed.setDescription(cut((page.name().isEmpty() ? "" : "**" + page.name() + "**\n") + page.text(), 1500));
        page.facts().stream().limit(FACTS).forEach(f -> embed.addField(f.label(), cut(f.value(), 200), true));
        page.notes().stream().limit(2).forEach(n -> embed.addField(cut(n.title(), 200), cut(n.text(), LONGEST_FIELD), false));
        page.blocks().stream().limit(3).forEach(b -> embed.addField(b.title(), cut((b.text() == null ? "" : b.text() + "\n")
                + b.items().stream().limit(LINES).map(i -> "• " + i.text()).collect(Collectors.joining("\n"))
                + (b.items().size() > LINES ? "\n… und " + (b.items().size() - LINES) + " weitere" : ""), LONGEST_FIELD), false));
        return true;
    }

    private Optional<Page> page(String wanted) {
        String path = wanted.startsWith("/") && wanted.split("/").length == 3 && wiki.title(wanted.substring(1)).isPresent() ? wanted : wiki.best(wanted).map(Entry::path).orElse(null);
        return path == null ? Optional.empty() : Optional.of(wiki.page(path.split("/")[1], path.split("/")[2]));
    }

    private static String cut(String text, int longest) {
        return text.length() > longest ? text.substring(0, longest - 1).strip() + "…" : text;
    }
}
