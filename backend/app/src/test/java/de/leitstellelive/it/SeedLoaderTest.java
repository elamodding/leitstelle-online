package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.content.SeedLoader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;

/** Nachtragen der neuen Spalten in eine Datenbank, die schon Vorlagen enthält. */
class SeedLoaderTest extends IntegrationTest {

    private static final String EMPTIED = "b1-muellbehaelter";
    private static final String UNFILLED = "b1-kochstelle";

    @Autowired
    SeedLoader loader;

    /** Die Vorlagen teilen sich alle Tests, deshalb wieder auf den Auslieferungsstand bringen. */
    @AfterEach
    void restore() throws Exception {
        db.sql("UPDATE mission_templates SET escalations_json = NULL, reinforcements_json = NULL "
                + "WHERE key IN (:a, :b)").param("a", EMPTIED).param("b", UNFILLED).update();
        load();
    }

    @Test
    void nullColumnsAreFilledButExistingValuesStay() throws Exception {
        db.sql("UPDATE mission_templates SET escalations_json = '[]', reinforcements_json = '[]', credits = 12345 "
                + "WHERE key = :key").param("key", EMPTIED).update();
        long credits = 500;
        db.sql("UPDATE mission_templates SET escalations_json = NULL, reinforcements_json = NULL WHERE key = :key")
                .param("key", UNFILLED).update();

        load();

        assertThat(catalog.missionTemplate(EMPTIED).orElseThrow().escalations()).isEmpty();
        assertThat(catalog.missionTemplate(EMPTIED).orElseThrow().credits()).isEqualTo(12345);
        var filled = catalog.missionTemplate(UNFILLED).orElseThrow();
        assertThat(filled.escalations()).singleElement()
                .satisfies(e -> assertThat(e.template()).isEqualTo("b2-zimmer"));
        assertThat(filled.reinforcements()).isEmpty();
        assertThat(filled.credits()).isEqualTo(credits);
        assertThat(db.sql("SELECT count(*) FROM mission_templates "
                + "WHERE escalations_json IS NULL OR reinforcements_json IS NULL").query(Long.class).single()).isZero();
        db.sql("UPDATE mission_templates SET credits = 450 WHERE key = :key").param("key", EMPTIED).update();
    }

    @Test
    void personColumnsAreFilledButExistingValuesStay() throws Exception {
        String custom = "{\"min\": 4, \"max\": 4, \"probability\": 1}";
        db.sql("UPDATE mission_templates SET patients_json = :json::jsonb, prisoners_json = '{}' "
                + "WHERE key = 'pol-streit-gaststaette'").param("json", custom).update();
        db.sql("UPDATE mission_templates SET patients_json = NULL, prisoners_json = NULL "
                + "WHERE key = 'pol-haeuslicher-streit'").update();
        try {
            load();

            var kept = catalog.missionTemplate("pol-streit-gaststaette").orElseThrow();
            assertThat(kept.patients().min()).isEqualTo(4);
            assertThat(kept.prisoners().max()).isZero();
            var filled = catalog.missionTemplate("pol-haeuslicher-streit").orElseThrow();
            assertThat(filled.patients().certain()).isTrue();
            assertThat(filled.prisoners().probability()).isEqualTo(0.5);
        } finally {
            db.sql("UPDATE mission_templates SET patients_json = NULL, prisoners_json = NULL "
                    + "WHERE key IN ('pol-streit-gaststaette', 'pol-haeuslicher-streit')").update();
            load();
        }
    }

    /** Zu jeder Wache bildet die Schule ihrer Organisation alles aus, was ihre Fahrzeuge und Anhänger verlangen. */
    @Test
    void theOwnSchoolTeachesEverythingAStationNeeds() {
        java.util.Set<String> missing = new java.util.TreeSet<>();
        for (var station : catalog.buildingTypes()) {
            var schools = catalog.buildingTypes().stream().filter(b -> b.org().equals(station.org()) && b.key().matches(".*(schule|akademie|ausbildungszentrum)")).toList();
            for (var training : catalog.trainings()) {
                if (training.active() && catalog.isUseful(training, station) && schools.stream().noneMatch(s -> training.isTaughtAt(s.key()))) {
                    missing.add(station.key() + " ohne " + training.key());
                }
            }
        }
        assertThat(missing).isEmpty();
    }

    private void load() throws Exception {
        loader.run(new DefaultApplicationArguments());
    }
}
