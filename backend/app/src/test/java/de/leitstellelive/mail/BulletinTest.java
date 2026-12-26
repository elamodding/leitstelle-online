package de.leitstellelive.mail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BulletinTest {

    private static Bulletin bulletin(String unsubscribe, String imprint) {
        return new Bulletin("Neues <Update>", "Ole", "## Version 1\n\nKurz\ngesagt.\n\n- Erster **Punkt**\n  geht weiter\n- <b>Zweiter</b>\n\nEnde",
                "Weil du ihn abonniert hast.", unsubscribe, null, imprint);
    }

    @Test
    void bothVersionsShowHeadingsItemsAndBoldText() {
        Bulletin b = bulletin("https://spiel.example.org/?newsletter=abc", "Ole Muster\nWeg 1");
        assertThat(LetterDesign.html(b, "https://spiel.example.org", false)).contains(">Version 1</h2>", ">Kurz gesagt.</p>",
                "Erster <strong>Punkt</strong> geht weiter</li>", "&lt;b&gt;Zweiter&lt;/b&gt;</li>\n</ul>", "Neues &lt;Update&gt;</h1>",
                "href=\"https://spiel.example.org/?newsletter=abc\"", "Ole Muster<br>Weg 1").doesNotContain("%s", "Weihnacht", "**");
        assertThat(LetterDesign.text(b, "https://spiel.example.org", true)).contains("Hallo Ole,", "VERSION 1", "\n- Erster Punkt geht weiter\n- <b>Zweiter</b>\n\nEnde",
                "Newsletter abbestellen: https://spiel.example.org/?newsletter=abc", "Ole Muster\nWeg 1", "Weihnachtszeit");
    }

    @Test
    void withoutAnAddressTheSettingsAreTheWayOut() {
        assertThat(LetterDesign.html(bulletin(null, ""), null, false)).contains("im Spiel in den Einstellungen").doesNotContain("href=");
        assertThat(LetterDesign.text(bulletin(null, ""), null, false)).contains("im Spiel in den Einstellungen").doesNotContain("Zum Spiel");
    }
}
