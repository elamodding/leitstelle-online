package de.leitstellelive.system;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Der Befehl auf dem Server zählt die Teile noch einmal auf. Stimmt die Reihenfolge nicht, löscht das Menü etwas anderes, als es anzeigt. */
class HardResetPartsTest {

    @Test
    void theCommandListsTheSamePartsInTheSameOrder() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (!Files.exists(root.resolve("installer/bin/leitstelle-live"))) {
            root = root.getParent();
        }
        String script = Files.readString(root.resolve("installer/bin/leitstelle-live"));
        Matcher parts = Pattern.compile("RESET_PARTS=\\(([^)]*)\\)").matcher(script);
        Matcher labels = Pattern.compile("RESET_LABELS=\\(\\n(.*?)'\\)", Pattern.DOTALL).matcher(script);
        assertThat(parts.find() && labels.find()).isTrue();
        assertThat(parts.group(1).split(" ")).containsExactlyElementsOf(Arrays.stream(HardReset.Part.values()).map(HardReset.Part::key).toList());
        List<String> shown = labels.group(1).lines().map(String::strip).toList();
        assertThat(shown).hasSize(HardReset.Part.values().length);
        assertThat(shown.get(HardReset.Part.FORUM.ordinal())).contains("Forum");
        assertThat(shown.get(HardReset.Part.GRAPHICS.ordinal())).contains("Grafikpacks");
    }
}
