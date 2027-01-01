package de.leitstellelive.discord;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DiscordIconsTest {

    private static final List<String> THERE = List.of("link", "schild", "a_blaulicht", "herz_rot", "computer", "gold");
    private final ObjectMapper mapper = new ObjectMapper();

    private String dressed(String text) {
        ObjectNode message = mapper.createObjectNode().put("content", text);
        DiscordIcons.dressWith(message, THERE);
        return message.get("content").asText();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            ## 🔗 Konto              | ## <:link:1> Konto
            🛡️ Schutz                | <:schild:1> Schutz
            🚨 Alarm 🚨              | <a:a_blaulicht:1> Alarm <a:a_blaulicht:1>
            🎫 Ticket                | 🎫 Ticket
            ❤️‍🔥 zusammengesetzt       | ❤️‍🔥 zusammengesetzt
            `🔗` bleibt              | `🔗` bleibt
            🔗🏻 getönt 🔗            | 🔗🏻 getönt <:link:1>
            https://a.de/🔗?b=🔗 🔗  | https://a.de/🔗?b=🔗 <:link:1>
            [Hier](https://a.de/🔗)  | [Hier](https://a.de/🔗)
            <:link:77> 🔗            | <:link:77> <:link:1>
            **[🚨 Zum Spiel](https://a.de)** | **<a:a_blaulicht:1> [Zum Spiel](https://a.de)**
            [🔗](https://a.de)       | [🔗](https://a.de)
            \\[🔗 Spiel](https://b.de) | \\[<:link:1> Spiel](https://b.de)
            """)
    void textsGetTheEmojisOfTheServer(String text, String wanted) {
        assertThat(dressed(text)).isEqualTo(wanted);
    }

    @Test
    void whatTheBotReadsBackHasNormalEmojis() {
        assertThat(DiscordIcons.plain(dressed("🖥️ Gerät und Messung"))).isEqualTo("🖥️ Gerät und Messung");
        assertThat(DiscordIcons.plain(dressed("🛡️ 🔗 ❤️"))).isEqualTo("🛡️ 🔗 ❤️");
        assertThat(DiscordIcons.plain("<:fremd:5>")).isEqualTo("<:fremd:5>");
        assertThat(DiscordIcons.same(dressed("🏅 Wir 👥"))).isEqualTo(DiscordIcons.same("🏅 Wir 👥"));
        assertThat(DiscordIcons.plain(null)).isNull();
    }

    /** Nur wenn der Kanal stimmt, wechselt auch eine alte Nachricht ihre Emojis. */
    @ParameterizedTest
    @CsvSource({"welcome, channel:welcome", "pings, channel:roles", "creators:2, channel:creators", "ticketboard, channel:ticketboard", "channel:help, channel:help"})
    void fixedMessagesAreFoundInTheirChannel(String text, String channel) {
        assertThat(DiscordIcons.channelOf(text)).isEqualTo(channel);
    }

    @Test
    void tooLongTextsStayAsTheyAre() {
        String text = "🔗".repeat(900);
        assertThat(dressed(text)).isEqualTo(text);
    }

    @Test
    void labelsPassTheirEmojiToTheButton() throws Exception {
        ObjectNode message = (ObjectNode) mapper.readTree("""
                {"components": [{"type": 1, "components": [
                  {"type": 2, "style": 1, "custom_id": "a", "label": "🚨 Los"}, {"type": 2, "style": 1, "custom_id": "b", "label": "Link", "emoji": {"name": "🔗"}},
                  {"type": 2, "style": 1, "custom_id": "c", "label": "🎫 Ticket"}]},
                 {"type": 1, "components": [{"type": 3, "custom_id": "d", "options": [{"label": "🛡️ Schutz", "value": "🛡️"}]}]}]}""");
        DiscordIcons.dressWith(message, THERE);
        assertThat(message.at("/components/0/components/0").toString()).contains("\"label\":\"Los\"", "\"name\":\"a_blaulicht\",\"id\":\"1\",\"animated\":true");
        assertThat(message.at("/components/0/components/1/emoji/id").asText()).isEqualTo("1");
        assertThat(message.at("/components/0/components/2").toString()).contains("🎫 Ticket").doesNotContain("emoji");
        assertThat(message.at("/components/1/components/0/options/0").toString()).contains("\"label\":\"Schutz\"", "\"value\":\"🛡️\"", "\"name\":\"schild\"");
    }

    @Test
    void everyReplacementIsDrawn() throws Exception {
        Set<String> drawn = new HashSet<>();
        StreamSupport.stream(mapper.readTree(DiscordIcons.class.getResourceAsStream("/discord/bilder.json")).get("emojis").spliterator(), false)
                .forEach(e -> drawn.add(e.asText().replaceFirst("\\..*", "")));
        assertThat(drawn).hasSize(500).containsAll(DiscordIcons.names());
    }
}
