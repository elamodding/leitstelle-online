package de.leitstellelive.routing;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.routing.ImportProgress.Phase;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class ImportProgressTest {

    @TempDir
    Path folder;

    @Test
    void followsTheMessagesOfGraphHopperAndNeverGoesBack() {
        ImportProgress progress = new ImportProgress(folder.resolve("fehlt.osm.pbf"), false);
        int last = progress.percent();
        for (String message : new String[] {"pass1 - start", "pass1 - start reading OSM ways", "pass2 - start",
                "Finished reading OSM file. pass1: 0s", "Finished reading OSM file: /x, nodes: 1", "Creating CH preparations, x",
                "node, nodes:      2,000, shortcuts:          0, updates:  0",
                "node, nodes:      1,000, shortcuts:        500, updates:  0",
                "node, nodes:          0, shortcuts:        900, updates:  0", "flushing graph car|RAM_STORE"}) {
            progress.onLog(message);
            assertThat(progress.percent()).as(message).isBetween(last, 100);
            last = progress.percent();
        }
        assertThat(last).isEqualTo(96);
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void usesThePositionInTheFile() throws Exception {
        Path file = Files.write(folder.resolve("halb.osm.pbf"), new byte[1000]);
        ImportProgress progress = new ImportProgress(file, true);
        progress.enter(Phase.PLACES);
        int atStart = progress.percent();
        try (InputStream in = new java.io.FileInputStream(file.toFile())) {
            in.readNBytes(500);
            assertThat(progress.percent()).isEqualTo(76).isGreaterThan(atStart);
            in.readNBytes(500);
            assertThat(progress.percent()).isEqualTo(100);
        }
    }
}
