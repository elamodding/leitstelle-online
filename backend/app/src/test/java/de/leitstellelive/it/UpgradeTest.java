package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Wachen aus Versionen ohne Personal erhalten beim Start Personal und Besatzungen. */
class UpgradeTest extends StaffFixtures {

    @Value("${spring.datasource.url}")
    String url;
    @Value("${spring.datasource.username}")
    String username;
    @Value("${spring.datasource.password}")
    String password;

    /** Stand nach der Migration V5: kein Personal, Fahrzeuge voll besetzt ohne Ausbildungen. */
    private void asOldVersion(Client client) {
        db.sql("DELETE FROM personnel WHERE user_id = :u").param("u", client.id).update();
        db.sql("UPDATE buildings SET staffed = false WHERE user_id = :u").param("u", client.id).update();
        db.sql("UPDATE vehicles v SET crew = t.max_crew, crew_trainings_json = '{}' FROM vehicle_types t "
                + "WHERE t.id = v.type_id AND v.user_id = :u").param("u", client.id).update();
    }

    private List<Map<String, Object>> snapshot(Client client) {
        List<Map<String, Object>> result = db.sql("SELECT id, building_id, vehicle_id, name, "
                        + "trainings_json::text AS t FROM personnel WHERE user_id = :u ORDER BY id")
                .param("u", client.id).query().listOfRows();
        result.addAll(db.sql("SELECT id, crew, status, crew_trainings_json::text AS t, version FROM vehicles "
                + "WHERE user_id = :u ORDER BY id").param("u", client.id).query().listOfRows());
        return result;
    }

    @Test
    void oldStationsGetFullCrewsWithRequiredTrainings() {
        Client player = rich();
        long fire = station(player);
        long ems = building(player, "rettungswache", "Rettung");
        long doctorBase = building(player, "notarztstandort", "Notarzt");
        long busy = bought(player, fire, "lf-20");
        long idle = bought(player, fire, "lf-20");
        long rtw = bought(player, ems, "rtw");
        long nef = bought(player, ems, "nef");
        travelMillis = 50;
        player.alarm(mission(player, 600, 100), busy);
        awaitStatus(busy, 4);
        asOldVersion(player);

        personnel.run(null);

        assertThat(status(busy)).isEqualTo(4);
        for (long vehicle : new long[] {busy, idle}) {
            assertThat(crewOf(vehicle)).hasSize(9);
            assertThat(crew(vehicle)).isEqualTo(9);
        }
        assertThat(status(idle)).isEqualTo(2);
        // Die Besatzungen sind größer als das Grundpersonal, also bleibt niemand übrig.
        assertThat(staffOf(fire)).hasSize(18);
        assertThat(staffOf(ems)).hasSize(4);
        assertThat(crew(rtw)).isEqualTo(2);
        assertThat(crewOf(nef)).hasSize(2);
        assertThat(trained(nef, "notarzt")).isEqualTo(1);
        assertThat(status(nef)).isEqualTo(2);
        assertThat(staffOf(doctorBase)).hasSize(2);
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id AND jsonb_exists(trainings_json, 'notarzt')",
                doctorBase, Long.class)).isEqualTo(1);
        assertThat(value("SELECT count(*) FROM buildings WHERE user_id = :id AND NOT staffed", player.id,
                Long.class)).isZero();

        var after = snapshot(player);
        personnel.run(null);
        assertThat(snapshot(player)).isEqualTo(after);
    }

    @Test
    void remainingBaseStaffIsAddedBesideSmallCrews() {
        Client player = player();
        long station = station(player);
        long vehicle = bought(player, station, "tsf-w");
        asOldVersion(player);

        personnel.run(null);

        assertThat(crewOf(vehicle)).hasSize(6);
        assertThat(staffOf(station)).hasSize(12);
        assertThat(freeOf(station)).hasSize(6);
    }

    /** Übernimmt die Spalten, die es im alten Stand schon gab. */
    private static void copyFromPublic(JdbcClient old, String schema, String table) {
        String columns = old.sql("SELECT string_agg(column_name, ', ') FROM information_schema.columns "
                        + "WHERE table_schema = :schema AND table_name = :table").param("schema", schema)
                .param("table", table).query(String.class).single();
        old.sql("INSERT INTO " + table + " (" + columns + ") SELECT " + columns + " FROM public." + table).update();
        // Der Zähler zieht nicht von selbst mit, sonst stößt eine Migration mit neuen Zeilen an die kopierten Kennungen.
        old.sql("SELECT setval(pg_get_serial_sequence(:table, 'id'), (SELECT max(id) FROM " + table + "))")
                .param("table", schema + "." + table).query(Long.class).single();
    }

    /** Die Erweiterungen aus V118, V198 und V207 hängt jede Aktualisierung hinten an, hier geht es um die davor. */
    private static final String NOT_CLINIC = " AND e ->> 'key' NOT IN ('zentrale-notaufnahme', 'op-trakt', 'radiologie', 'zentrallabor', 'herzkatheterlabor', "
            + "'stroke-unit', 'kreisssaal', 'ambulanzzentrum', 'verlegungsdienst', 'psychiatrie', 'psychiatrie-station', 'tagesklinik', "
            + "'hno', 'augenheilkunde', 'gastroenterologie', 'pneumologie', 'nephrologie', 'onkologie', 'orthopaedie', 'geriatrie', "
            + "'verbrennungsmedizin', 'infektiologie', 'palliativmedizin', 'rehaklinik', 'rehaklinik-2', 'rehaklinik-3', 'endoskopiezentrum', 'dialysezentrum', "
            + "'infusionsambulanz', 'verbrennungszentrum', 'infektionsstation', 'intensivstation-2', 'neonatologie', 'hybrid-op', 'ambulantes-op-zentrum', 'blutbank', "
            + "'apotheke', 'komfortstation', 'lehrkrankenhaus', 'verlegungsdienst-2')";

    /** V15 überschreibt ein bearbeitetes Krankenhaus nicht, ergänzt aber die neuen Abteilungen. */
    @Test
    void migrationAddsDepartmentsToAnEditedHospital() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("14").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"kardiologie\", \"cost\": 1}, "
                    + "{\"key\": \"urologie\", \"cost\": 2}]' WHERE key = 'krankenhaus'").update();
            old.sql("INSERT INTO content_versions (kind, key, data_json, admin_name) "
                    + "VALUES ('building-types', 'krankenhaus', '{}', 'x')").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT string_agg((e ->> 'key') || ' ' || (e ->> 'cost'), ', ') FROM building_types, "
                    + "jsonb_array_elements(extensions_json) e WHERE building_types.key = 'krankenhaus'" + NOT_CLINIC)
                    .query(String.class).single()).isEqualTo("hubschrauberlandeplatz 60000, kardiologie 1, urologie 2, gynaekologie 70000, "
                    + "neurochirurgie 70000, kardiochirurgie 70000, grosskrankenhaus 200000, "
                    + "rettungswache 60000, rettungswache-ausbau 45000, kinderrettung 70000");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V17: Vorhandene Kräfte haben den Atemschutz schon, unterbesetzte Fahrzeuge werden einsatzbereit. */
    @Test
    void migrationTrainsExistingFirefightersAndReleasesThinCrews() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("16").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "vehicle_types");
            old.sql("UPDATE building_types SET properties_json = jsonb_set(properties_json, '{staff}', "
                    + "'[{\"count\": 12, \"trainings\": []}]') WHERE key = 'feuerwache'").update();
            old.sql("INSERT INTO users (name, email, password_hash) VALUES ('x', 'x@example.org', 'x')").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom) SELECT u.id, t.id, t.key, "
                    + "ST_SetSRID(ST_MakePoint(11, 50), 4326)::geography FROM users u, building_types t "
                    + "WHERE t.key IN ('feuerwache', 'rettungswache')").update();
            old.sql("INSERT INTO personnel (user_id, building_id, name, trainings_json) "
                    + "SELECT user_id, id, name, '[]' FROM buildings").update();
            old.sql("INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, geom) "
                    + "SELECT b.user_id, b.id, t.id, t.key, 1, 6, b.geom FROM buildings b, vehicle_types t "
                    + "WHERE b.name = 'feuerwache' AND t.key IN ('lf-20', 'gw-gefahrgut')").update();
            old.sql("INSERT INTO missions (user_id, org, keyword, description, address, geom, requirements_json, credits, "
                    + "duration_seconds, work_remaining_ms, created_at) SELECT id, 'fire', 'x', 'x', 'x', "
                    + "ST_SetSRID(ST_MakePoint(11, 50), 4326)::geography, '[]', 1, 1, 1, now() FROM users").update();
            old.sql("UPDATE vehicles SET next_mission_id = (SELECT id FROM missions) WHERE callsign = 'lf-20'").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT v.callsign FROM vehicle_queue q JOIN vehicles v ON v.id = q.vehicle_id "
                    + "JOIN missions m ON m.id = q.mission_id").query(String.class).list())
                    .as("vorgemerkter Folgeeinsatz bleibt").containsExactly("lf-20");

            assertThat(old.sql("SELECT name || trainings_json FROM personnel").query(String.class).list())
                    .containsExactlyInAnyOrder("feuerwache[\"agt\"]", "rettungswache[\"notfallsanitaeter\"]");
            assertThat(old.sql("SELECT callsign || ' ' || status || ' ' || (crew_trainings_json ->> 'agt') "
                    + "FROM vehicles").query(String.class).list())
                    .containsExactlyInAnyOrder("lf-20 2 1", "gw-gefahrgut 6 1");
            assertThat(old.sql("SELECT properties_json -> 'staff' -> 0 ->> 'trainings' FROM building_types "
                    + "WHERE key = 'feuerwache'").query(String.class).single()).isEqualTo("[\"agt\"]");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V211 schenkt vorhandenen Rettungswagen den Notfallsanitäter. Wer ihn gerade lernt, bekommt ihn nicht doppelt. */
    @Test
    void migrationGivesEveryAmbulanceAParamedic() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("210").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            for (String table : List.of("building_types", "vehicle_types", "trainings")) {
                old.sql("DELETE FROM " + table).update();
                copyFromPublic(old, schema, table);
            }
            old.sql("UPDATE vehicle_types SET required_trainings_json = '[]' WHERE key = 'rtw'").update();
            old.sql("INSERT INTO users (name, email, password_hash) VALUES ('x', 'x@example.org', 'x')").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom) SELECT u.id, t.id, n, ST_SetSRID(ST_MakePoint(11, 50), 4326)::geography "
                    + "FROM users u, building_types t, unnest(ARRAY['voll', 'lehrgang', 'verliehen', 'ausleihe', 'ehrenamt']) n WHERE t.key = 'rettungswache'").update();
            old.sql("INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, geom) SELECT b.user_id, b.id, t.id, b.name, 2, 2, b.geom "
                    + "FROM buildings b, vehicle_types t WHERE b.name <> 'verliehen' AND t.key = 'rtw'").update();
            old.sql("INSERT INTO vehicle_loans (vehicle_id, owner_id, home_id, borrower_id, ends_at) SELECT v.id, v.user_id, h.id, v.user_id, now() "
                    + "FROM vehicles v, buildings h WHERE v.callsign = 'ausleihe' AND h.name = 'verliehen'").update();
            old.sql("INSERT INTO personnel (user_id, building_id, name, vehicle_id) SELECT b.user_id, b.id, b.name || i, CASE WHEN i < 3 AND b.name <> 'ehrenamt' THEN v.id END "
                    + "FROM buildings b LEFT JOIN vehicles v ON v.building_id = b.id, generate_series(1, 4) i").update();
            old.sql("INSERT INTO courses (user_id, building_id, training_id, ends_at) SELECT b.user_id, b.id, t.id, now() FROM buildings b, trainings t "
                    + "WHERE b.name = 'lehrgang' AND t.key = 'notfallsanitaeter'").update();
            old.sql("UPDATE personnel SET course_id = (SELECT id FROM courses) WHERE name IN ('lehrgang3', 'lehrgang4', 'ehrenamt1', 'ehrenamt2', 'ehrenamt3')").update();
            old.sql("UPDATE buildings SET volunteer = true WHERE name = 'ehrenamt'").update();
            // Zwei eigene RTW ohne feste Besatzung, der dritte ist verliehen.
            old.sql("INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, geom) SELECT b.user_id, b.id, t.id, 'weit', 2, 2, b.geom "
                    + "FROM buildings b, vehicle_types t, generate_series(1, 2) WHERE b.name = 'verliehen' AND t.key = 'rtw'").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT regexp_replace(name, '\\d', '') || ' ' || count(*) FROM personnel WHERE trainings_json = '[\"notfallsanitaeter\"]' "
                    + "GROUP BY regexp_replace(name, '\\d', '')").query(String.class).list())
                    .as("je RTW einer, mindestens zwei, der verliehene zählt mit, der laufende Lehrgang auch")
                    .containsExactlyInAnyOrder("voll 2", "lehrgang 1", "verliehen 3", "ausleihe 2", "ehrenamt 1");
            assertThat(old.sql("SELECT count(*) FROM personnel WHERE course_id IS NOT NULL AND trainings_json <> '[]'").query(Long.class).single()).isZero();
            assertThat(old.sql("SELECT count(*) FROM vehicles WHERE callsign <> 'weit' AND (crew_trainings_json ->> 'notfallsanitaeter')::int > 0")
                    .query(Long.class).single()).as("auch der RTW der ehrenamtlichen Wache, deren Leute gerade im Lehrgang sitzen").isEqualTo(4);
            assertThat(old.sql("SELECT required_trainings_json ->> 0 FROM vehicle_types WHERE key = 'rtw'").query(String.class).single())
                    .contains("notfallsanitaeter");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V16 ergänzt Pumpenleistung, ohne eigene Werte zu überschreiben. */
    @Test
    void migrationAddsPumpPower() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("15").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "vehicle_types");
            copyFromPublic(old, schema, "mission_templates");
            old.sql("UPDATE vehicle_types SET capabilities_json = capabilities_json - 'pump'").update();
            old.sql("UPDATE vehicle_types SET capabilities_json = capabilities_json || '{\"pump\": 7}' WHERE key = 'tsf'").update();
            old.sql("UPDATE mission_templates SET requirements_json = '[]'").update();
            old.sql("INSERT INTO content_versions (kind, key, data_json, admin_name) "
                    + "VALUES ('mission-templates', 'thw-deichsicherung', '{}', 'x')").update();

            Flyway.configure().dataSource(source).schemas(schema).target("16").load().migrate();

            assertThat(old.sql("SELECT key || ' ' || (capabilities_json ->> 'pump') FROM vehicle_types "
                    + "WHERE key IN ('tsf', 'lf-20', 'dlk-23')").query(String.class).list())
                    .containsExactlyInAnyOrder("tsf 7", "lf-20 2000", null);
            assertThat(old.sql("SELECT key || ' ' || (requirements_json -> 0 ->> 'amount') FROM mission_templates "
                    + "WHERE requirements_json <> '[]'").query(String.class).list())
                    .hasSize(4).contains("h1-wasser-keller 800");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** Vorhandene Wachen behalten mit V12 und V13 ihre Stellplätze als Ausbaustufen, neue beginnen mit einem. */
    @Test
    void migrationToSmallStationsKeepsExistingSlots() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("11").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            old.sql("INSERT INTO users (name, email, password_hash, credits) VALUES ('alt', 'alt@example.org', 'x', 7)")
                    .update();
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "vehicle_types");
            old.sql("UPDATE building_types SET base_slots = 4, base_cost = 80000, extensions_json = '[]', "
                    + "properties_json = properties_json - 'volunteerOption' WHERE key = 'feuerwache'").update();
            old.sql("UPDATE building_types SET base_slots = 3, extensions_json = '[{\"key\": \"stellplaetze\", "
                    + "\"name\": \"x\", \"cost\": 1, \"slots\": 9}, {\"key\": \"zellentrakt\", \"name\": \"x\", "
                    + "\"cost\": 1, \"cells\": 8}]' WHERE key IN ('rettungswache', 'polizeirevier', 'thw-ortsverband')")
                    .update();
            old.sql("INSERT INTO content_versions (kind, key, data_json, admin_name) "
                    + "VALUES ('building-types', 'thw-ortsverband', '{}', 'x')").update();
            old.sql("UPDATE vehicle_types SET capabilities_json = capabilities_json - 'starter'").update();
            old.sql("INSERT INTO game_settings VALUES ('economy.hireCost', '300')").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom, staffed, level) SELECT (SELECT id FROM users), "
                    + "id, key, ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography, true, 2 "
                    + "FROM building_types WHERE key IN ('feuerwache', 'rettungswache', 'polizeirevier', 'thw-ortsverband', 'krankenhaus')")
                    .update();
            old.sql("UPDATE buildings SET extensions_json = '[\"stellplaetze\", \"zellentrakt\"]' "
                    + "WHERE name = 'polizeirevier'").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            Map<String, String> stages = new java.util.HashMap<>();
            old.sql("SELECT name, level || '/' || bonus_slots || '/' || extensions_json::text AS stage FROM buildings")
                    .query(rs -> {
                        stages.put(rs.getString("name"), rs.getString("stage"));
                    });
            // 2 × 4, 2 × 3, 2 × 3 + 9 mit höchstens 9 Stufen, 2 × 3 ohne neuen Gebäudetyp.
            assertThat(stages).containsEntry("feuerwache", "7/0/[]").containsEntry("rettungswache", "5/0/[]")
                    .containsEntry("polizeirevier", "9/5/[\"zellentrakt\"]").containsEntry("thw-ortsverband", "1/2/[]")
                    .containsEntry("krankenhaus", "1/0/[\"hubschrauberlandeplatz\"]");
            Map<String, Object> type = old.sql("SELECT base_slots, base_cost, "
                    + "jsonb_path_exists(extensions_json, '$[*] ? (@.key == \"stellplaetze\")') AS old, "
                    + "properties_json->>'volunteerOption' AS option FROM building_types WHERE key = 'feuerwache'")
                    .query().singleRow();
            assertThat(type).containsEntry("base_slots", 1).containsEntry("base_cost", 50_000L)
                    .containsEntry("old", false).containsEntry("option", "true");
            assertThat(old.sql("SELECT key FROM vehicle_types WHERE jsonb_exists(capabilities_json, 'starter') "
                    + "AND org = 'fire'")
                    .query(String.class).list()).containsExactlyInAnyOrder("tsf-w", "lf-20", "hlf-20");
            assertThat(old.sql("SELECT count(*) FROM game_settings WHERE key = 'economy.hireCost'").query(Long.class)
                    .single()).isZero();
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V21 gibt dem alten GW-L2 einen neuen Schlüssel, auch in seinen früheren Versionen. */
    @Test
    void migrationRenamesTheOldLogisticsVehicle() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("20").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "vehicle_types");
            old.sql("DELETE FROM vehicle_types WHERE key = 'gw-l2-wasser'").update();
            old.sql("INSERT INTO content_versions (kind, key, data_json, admin_name) VALUES ('vehicle-types', 'gw-l2', "
                    + "'{\"active\": true, \"data\": {\"key\": \"gw-l2\", \"cost\": 5}}', 'x')").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT key FROM vehicle_types WHERE key LIKE 'gw-l2%'").query(String.class).list())
                    .containsExactly("gw-l2-wasser");
            assertThat(old.sql("SELECT key || ' ' || (data_json -> 'data' ->> 'key') || ' ' || (data_json -> 'data' ->> 'cost') "
                    + "FROM content_versions").query(String.class).list()).containsExactly("gw-l2-wasser gw-l2-wasser 5");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V23 öffnet das THW für neue Spieler, lässt aber eigene Grenzen des Teams stehen. */
    @Test
    void migrationOpensTheThwForNewPlayers() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            for (String before : List.of("3", "5")) {
                db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
                Flyway.configure().dataSource(source).schemas(schema).target("22").load().migrate();
                JdbcClient old = JdbcClient.create(source);
                copyFromPublic(old, schema, "vehicle_types");
                copyFromPublic(old, schema, "building_types");
                old.sql("UPDATE vehicle_types SET capabilities_json = capabilities_json - 'starter'").update();
                old.sql("UPDATE building_types SET properties_json = jsonb_set(properties_json - 'startAreas', "
                        + "'{minBuildings}', '" + before + "') WHERE key = 'thw-ortsverband'").update();

                if (before.equals("5")) {
                    old.sql("UPDATE building_types SET extensions_json = '[]' WHERE key = 'thw-ortsverband'").update();
                }

                Flyway.configure().dataSource(source).schemas(schema).load().migrate();

                assertThat(old.sql("SELECT properties_json ->> 'minBuildings' FROM building_types "
                        + "WHERE key = 'thw-ortsverband'").query(String.class).single())
                        .isEqualTo(before.equals("3") ? "0" : "5");
                if (before.equals("5")) {
                    assertThat(old.sql("SELECT properties_json #>> '{startAreas,0,key}' || jsonb_array_length("
                            + "properties_json -> 'startAreas') FROM building_types WHERE key = 'thw-ortsverband'")
                            .query(String.class).single()).as("ohne Erweiterungen bleibt der Grundfachbereich")
                            .isEqualTo("bergung1");
                    continue;
                }
                assertThat(old.sql("SELECT (SELECT properties_json -> 'startAreas' FROM building_types b "
                                + "WHERE b.key = 'thw-ortsverband') = (SELECT properties_json -> 'startAreas' "
                                + "FROM public.building_types b WHERE b.key = 'thw-ortsverband')")
                        .query(Boolean.class).single()).isTrue();
                assertThat(old.sql("SELECT count(*) FROM vehicle_types WHERE capabilities_json ? 'starter'"
                        .replace("?", "??")).query(Long.class).single()).isEqualTo(14);
            }
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V22 macht aus fest verbundenen Boots-Gespannen ein Zugfahrzeug mit Anhänger, auch mitten im Einsatz. */
    @Test
    void migrationTurnsBoatVehiclesIntoTrailers() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("21").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            for (String table : List.of("building_types", "vehicle_types", "equipment_types")) {
                copyFromPublic(old, schema, table);
                old.sql("SELECT setval(pg_get_serial_sequence('" + schema + "." + table + "', 'id'), 100000)")
                        .query(Long.class).single();
            }
            old.sql("DELETE FROM vehicle_types WHERE key = 'zf-see'").update();
            old.sql("DELETE FROM equipment_types WHERE key LIKE 'anh-srb%'").update();
            old.sql("UPDATE equipment_types SET allowed_building_types_json = '[\"feuerwache\"]' WHERE key = 'anh-mzb'")
                    .update();
            old.sql("UPDATE vehicle_types SET capabilities_json = capabilities_json - 'load' WHERE key = 'mzf'").update();
            old.sql("UPDATE equipment_types SET carriers_json = carriers_json - 'mzf'").update();
            old.sql("INSERT INTO vehicle_types (key, name, short_name, org, min_crew, max_crew, radio_code, cost, "
                    + "allowed_building_types_json, icon) SELECT k, k, k, 'sea', 3, 5, '81', 1, '[\"wasserrettungswache\", \"feuerwache\"]', 'boat' "
                    + "FROM unnest(ARRAY['mzb-gespann', 'srb-gespann', 'srb-schwer']) k").update();
            old.sql("INSERT INTO users (name, email, password_hash, credits) VALUES ('alt', 'alt@example.org', 'x', 7)")
                    .update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom, staffed) SELECT (SELECT id FROM users), id, key, "
                    + "ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography, true FROM building_types "
                    + "WHERE key IN ('feuerwache', 'wasserrettungswache', 'seenotrettungsstation')").update();
            old.sql("INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, geom) "
                    + "SELECT b.user_id, b.id, t.id, b.name || ' ' || t.key, 4, s, b.geom FROM (VALUES "
                    + "('feuerwache', 'mzb-gespann', 4), ('feuerwache', 'lf-10', 2), ('wasserrettungswache', 'mzb-gespann', 2), "
                    + "('seenotrettungsstation', 'srb-gespann', 3), ('seenotrettungsstation', 'srb-schwer', 6)) AS v (b, t, s) "
                    + "JOIN buildings b ON b.name = v.b JOIN vehicle_types t ON t.key = v.t").update();
            old.sql("INSERT INTO equipment (user_id, building_id, type_id) SELECT b.user_id, b.id, t.id FROM buildings b, "
                    + "equipment_types t WHERE b.name = 'feuerwache' AND t.key = 'anh-schlauch'").update();
            old.sql("INSERT INTO aao_presets (user_id, name, color, requirements_json, sort) SELECT id, 'Boot', 'red', "
                    + "'[{\"kind\": \"type\", \"key\": \"srb-schwer\", \"count\": 2}, "
                    + "{\"kind\": \"type\", \"key\": \"lf-10\", \"count\": 1}, "
                    + "{\"kind\": \"role\", \"key\": \"SRBS\", \"count\": 1}]', 1 FROM users").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT concat_ws(' ', v.callsign, v.status, vt.key, et.key) FROM vehicles v "
                    + "JOIN vehicle_types vt ON vt.id = v.type_id JOIN equipment e ON e.vehicle_id = v.id "
                    + "AND e.building_id = v.building_id JOIN equipment_types et ON et.id = e.type_id").query(String.class).list())
                    .containsExactlyInAnyOrder("feuerwache mzb-gespann 4 gw-wasserrettung anh-mzb",
                            "feuerwache lf-10 2 lf-10 anh-schlauch",
                            "wasserrettungswache mzb-gespann 2 gw-wasserrettung anh-mzb",
                            "seenotrettungsstation srb-gespann 3 zf-see anh-srb",
                            "seenotrettungsstation srb-schwer 2 zf-see anh-srb-schwer");
            assertThat(old.sql("SELECT extensions_json::text FROM buildings ORDER BY name").query(String.class).list())
                    .containsExactly("[\"anhaenger-stellplatz-1\"]", "[]", "[]");
            assertThat(old.sql("SELECT count(*) FROM vehicle_types WHERE active AND key IN ('mzb-gespann', 'srb-gespann', "
                    + "'srb-schwer')").query(Long.class).single()).isZero();
            assertThat(old.sql("SELECT allowed_building_types_json::text FROM vehicle_types WHERE key = 'mzb-gespann'")
                    .query(String.class).single()).isEqualTo("[\"wasserrettungswache\"]");
            assertThat(old.sql("SELECT allowed_building_types_json::text FROM equipment_types WHERE key = 'anh-mzb'")
                    .query(String.class).single()).contains("feuerwache", "wasserrettungswache");
            assertThat(old.sql("SELECT (capabilities_json ->> 'load')::int FROM vehicle_types WHERE key = 'mzf'")
                    .query(Integer.class).single()).isEqualTo(15);
            assertThat(old.sql("SELECT key FROM equipment_types WHERE kind = 'MODULE' AND allowed_building_types_json @> '[\"feuerwache\"]' "
                    + "AND (size <= 15) <> (carriers_json @> '[\"mzf\"]')").query(String.class).list())
                    .isEmpty();
            assertThat(old.sql("SELECT string_agg(concat_ws(' ', i ->> 'kind', i ->> 'key', i ->> 'count'), ', ') "
                    + "FROM aao_presets, jsonb_array_elements(requirements_json) i").query(String.class).single())
                    .isEqualTo("role SRBS 3, type lf-10 1");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V60 macht aus dem Lkw NEA 50 einen MzGW mit Anhänger. */
    @Test
    void migrationTurnsTheGeneratorTruckIntoATrailer() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("59").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            for (String table : List.of("building_types", "vehicle_types", "equipment_types", "mission_templates")) {
                copyFromPublic(old, schema, table);
            }
            old.sql("UPDATE mission_templates SET unlock_json = '{\"buildings\": {\"thw-ortsverband\": 1}, \"vehicles\": 2}' "
                    + "WHERE key = 'thw-kuehlhaus-strom'").update();
            old.sql("DELETE FROM vehicle_types WHERE key = 'nea-50'").update();
            // So alt, dass es den Anhänger noch nicht gibt.
            old.sql("DELETE FROM equipment_types WHERE key = 'thw-anh-nea-50'").update();
            old.sql("INSERT INTO vehicle_types (id, key, name, short_name, org, min_crew, max_crew, radio_code, cost, "
                    + "allowed_building_types_json, icon) VALUES (900000, 'nea-50', 'Lkw', 'Lkw NEA 50', 'thw', 2, 3, '24/43', 1, "
                    + "'[\"thw-ortsverband\"]', 'truck')").update();
            old.sql("INSERT INTO users (name, email, password_hash) VALUES ('x', 'x@example.org', 'x')").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom, staffed) SELECT u.id, t.id, 'OV', "
                    + "ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography, true FROM users u, building_types t "
                    + "WHERE t.key = 'thw-ortsverband'").update();
            old.sql("INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, geom) "
                    + "SELECT b.user_id, b.id, 900000, c, n, s, b.geom FROM buildings b, (VALUES ('Heros Bremen 1 24/43', 2, 2), "
                    + "('Heros Bremen 1 28/43', 3, 6), ('Unser Strom', 3, 4), ('Heros leer 1 24/43', 0, 6)) AS v (c, n, s)").update();
            old.sql("INSERT INTO personnel (user_id, building_id, vehicle_id, name) SELECT v.user_id, v.building_id, v.id, 'p' "
                    + "FROM vehicles v, generate_series(1, v.crew)").update();
            old.sql("INSERT INTO aao_presets (user_id, name, color, requirements_json, sort) SELECT id, 'Strom', 'red', "
                    + "'[{\"kind\": \"type\", \"key\": \"nea-50\", \"count\": 1}]', 1 FROM users").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT concat_ws(', ', v.callsign, v.crew, (SELECT count(*) FROM personnel p WHERE p.vehicle_id = v.id), "
                    + "v.status, vt.key, et.key) FROM vehicles v JOIN vehicle_types vt ON vt.id = v.type_id "
                    + "JOIN equipment e ON e.vehicle_id = v.id JOIN equipment_types et ON et.id = e.type_id").query(String.class).list())
                    .containsExactlyInAnyOrder("Heros Bremen 1 24/55, 3, 3, 2, mzgw, thw-anh-nea-50",
                            "Heros Bremen 1 28/55, 3, 3, 2, mzgw, thw-anh-nea-50",
                            "Unser Strom, 3, 3, 4, mzgw, thw-anh-nea-50",
                            "Heros leer 1 24/55, 0, 0, 6, mzgw, thw-anh-nea-50");
            assertThat(old.sql("SELECT active FROM vehicle_types WHERE key = 'nea-50'").query(Boolean.class).single()).isFalse();
            assertThat(old.sql("SELECT requirements_json -> 0 ->> 'key' FROM aao_presets").query(String.class).single()).isEqualTo("NEA");
            assertThat(old.sql("SELECT unlock_json -> 'extensions' ->> 0 FROM mission_templates WHERE key = 'thw-kuehlhaus-strom'")
                    .query(String.class).single()).isEqualTo("tz1-notversorgung");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V143 macht aus dem Anhänger Schreitbagger ein Fahrzeug an derselben Wache, der gezahlte Preis zieht mit um. */
    @Test
    void migrationTurnsTheWalkingExcavatorIntoAVehicle() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("142").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "vehicle_types");
            old.sql("DELETE FROM vehicle_types WHERE key = 'thw-schreitbagger'").update();
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"tz1-notversorgung\"}, {\"key\": \"tz1-zugtrupp\"}, "
                    + "{\"key\": \"schreitbagger\", \"unlocks\": [\"thw-anh-schreitbagger\"], \"bays\": [{\"count\": 1, \"types\": [\"thw-anh-schreitbagger\"]}]}, "
                    + "{\"key\": \"fachgruppe-oelschaden\", \"cost\": 5, \"unlocks\": [\"thw-ab-separation\"]}]' WHERE key = 'thw-ortsverband'").update();
            old.sql("INSERT INTO equipment_types (key, name, short_name, kind, cost, size, carriers_json, capabilities_json, min_crew, "
                    + "required_trainings_json, allowed_building_types_json) VALUES ('thw-anh-schreitbagger', 'x', 'x', 'TRAILER', 47000, 0, '[]', '{}', 0, "
                    + "'[{\"key\": \"raeumgeraet\", \"count\": 1}]', '[]')").update();
            old.sql("INSERT INTO users (name, email, password_hash) VALUES ('x', 'x@example.org', 'x')").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom) SELECT u.id, t.id, 'OV', ST_SetSRID(ST_MakePoint(11, 50), 4326)::geography "
                    + "FROM users u, building_types t WHERE t.key = 'thw-ortsverband'").update();
            old.sql("INSERT INTO equipment (user_id, building_id, type_id) SELECT b.user_id, b.id, t.id FROM buildings b, equipment_types t").update();
            old.sql("INSERT INTO transactions (user_id, amount, balance_after, reason, ref_type, ref_id) SELECT user_id, -47000, 0, 'x', 'equipment', id FROM equipment")
                    .update();

            Flyway.configure().dataSource(source).schemas(schema).target("147").load().migrate();

            assertThat(old.sql("SELECT count(*) FROM equipment").query(Long.class).single()).isZero();
            assertThat(old.sql("SELECT t.key || ' ' || t.cost || ' ' || v.status || ' ' || x.amount || ' ' || b.name FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id "
                    + "JOIN buildings b ON b.id = v.building_id JOIN transactions x ON x.ref_type = 'vehicle' AND x.ref_id = v.id").query(String.class).single())
                    .isEqualTo("thw-schreitbagger 47000 2 -47000 OV");
            assertThat(old.sql("SELECT active FROM equipment_types WHERE key = 'thw-anh-schreitbagger'").query(Boolean.class).single()).isFalse();
            assertThat(old.sql("SELECT string_agg(e ->> 'key' || coalesce(' ' || (e ->> 'unlocks'), ''), ', ' ORDER BY n) FROM building_types, "
                    + "jsonb_array_elements(extensions_json) WITH ORDINALITY x(e, n) WHERE building_types.key = 'thw-ortsverband' AND n > 2").query(String.class).single())
                    .isEqualTo("schreitbagger [\"thw-schreitbagger\"], fachgruppe-oelschaden [\"thw-ab-separation\", \"mlw-oel\", \"lkw-7-lkr-oel\", \"thw-anh-oelsperre\", "
                            + "\"thw-anh-mzab\"], fachgruppe-sprengen [\"gw-sprengen\", \"mtw-sprengen\", \"thw-anh-dle\"], fachgruppe-infrastruktur [\"mlw-infrastruktur\", "
                            + "\"mtw-infrastruktur\"]");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V198 ergänzt Psychiatrie und Kinderstation nur, wo ihre Voraussetzung steht, und lässt Geändertes stehen. */
    @Test
    void migrationAddsPsychiatryAndChildrensWards() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("197").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "mission_templates");
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"eigene\"}, {\"key\": \"psychiatrie\", \"cost\": 7}]' WHERE key = 'krankenhaus'").update();
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"eigen\", \"bays\": [{\"count\": 3, \"types\": [\"anh-jugend\"]}]}]' WHERE key = 'feuerwache'").update();
            old.sql("UPDATE building_types SET properties_json = jsonb_set(properties_json #- '{clinic,stations,THERAPY}', '{departments}', '[\"Chirurgie\"]') "
                    + "WHERE key = 'bundeswehrkrankenhaus'").update();
            old.sql("UPDATE mission_templates SET patients_json = jsonb_set(patients_json, '{departments}', '[\"Neurologie\"]'), "
                    + "unlock_json = '{\"buildings\": {\"rettungswache\": 1}}' WHERE key = 'rd64-kt-psychiatrie'").update();

            Flyway.configure().dataSource(source).schemas(schema).target("206").load().migrate();

            assertThat(old.sql("SELECT string_agg(e ->> 'key' || coalesce(e ->> 'cost', ''), ' ' ORDER BY o) FROM building_types, "
                    + "jsonb_array_elements(extensions_json) WITH ORDINALITY AS x (e, o) WHERE key = 'krankenhaus'").query(String.class).single())
                    .as("ohne Pädiatrie weder Kinderstation noch Kinder- und Jugendpsychiatrie").isEqualTo("eigene psychiatrie7 psychiatrie-station90000 tagesklinik80000");
            assertThat(old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single()).contains("\"count\": 3", "[\"anh-jugend\", \"anh-al-18\", \"anh-co2\", \"anh-sww-500\", \"anh-tsa\"]");
            assertThat(old.sql("SELECT (properties_json -> 'departments')::text || (properties_json #>> '{clinic,stations,THERAPY}') FROM building_types "
                    + "WHERE key = 'bundeswehrkrankenhaus'").query(String.class).single()).isEqualTo("[\"Chirurgie\", \"Psychiatrie\"]3");
            assertThat(old.sql("SELECT (patients_json -> 'departments')::text || (unlock_json::jsonb -> 'extensions')::text FROM mission_templates "
                    + "WHERE key = 'rd64-kt-psychiatrie'").query(String.class).single()).isEqualTo("[\"Psychiatrie\"][\"psychiatrie\"]");
        } finally {
            JdbcClient.create(source).sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V206 stellt das WLF-K überall neben das WLF und lässt den Feuerwehrkran auch leichtere Lasten heben. */
    @Test
    void migrationAddsTheSwapTruckWithCrane() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("205").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            for (String table : java.util.List.of("building_types", "equipment_types", "vehicle_types", "mission_templates")) {
                copyFromPublic(old, schema, table);
            }
            old.sql("INSERT INTO callsign_schemes SELECT * FROM public.callsign_schemes ON CONFLICT DO NOTHING").update();
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"eigen\", \"unlocks\": [\"ab-kommunikation\"], \"bays\": [{\"count\": 4, \"types\": [\"wlf\"]}]}]' WHERE key = 'feuerwache'").update();
            old.sql("UPDATE equipment_types SET carriers_json = '[\"wlf\"]' WHERE key = 'ab-ruest'").update();
            old.sql("UPDATE vehicle_types SET capabilities_json = jsonb_set(capabilities_json, '{roles}', '[\"KRAN\"]') WHERE key = 'fwk'").update();
            old.sql("UPDATE mission_templates SET requirements_json = '[{\"type\": \"vehicle\", \"role\": \"KRAN\", \"count\": 1}]' WHERE key IN ('h2-baum-wohnhaus', 'h3-lkw-bergung')").update();
            old.sql("UPDATE callsign_schemes SET codes_json = '{\"wlf\": \"35\"}' WHERE key = 'BY'").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single())
                    .contains("\"count\": 4", "[\"wlf\", \"wlf-k\"]", "[\"ab-kommunikation\", \"ab-kranzubehoer\"]");
            assertThat(old.sql("SELECT carriers_json::text FROM equipment_types WHERE key = 'ab-ruest'").query(String.class).single()).isEqualTo("[\"wlf\", \"wlf-k\"]");
            assertThat(old.sql("SELECT (capabilities_json -> 'roles')::text FROM vehicle_types WHERE key = 'fwk'").query(String.class).single()).isEqualTo("[\"KRAN\", \"FWLADEKRAN\"]");
            assertThat(old.sql("SELECT string_agg(requirements_json -> 0 ->> 'role', ' ' ORDER BY key) FROM mission_templates WHERE key IN ('h2-baum-wohnhaus', 'h3-lkw-bergung')")
                    .query(String.class).single()).isEqualTo("FWLADEKRAN KRAN");
            assertThat(old.sql("SELECT codes_json ->> 'wlf-k' FROM callsign_schemes WHERE key = 'BY'").query(String.class).single()).isEqualTo("35");
        } finally {
            JdbcClient.create(source).sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V213 gibt dem ITH mit Winde und dem MTW der Medizinischen Task Force ihren Platz und allen Ländern die Kennungen. Eigenes bleibt. */
    @Test
    void migrationAddsTheIntensiveCareHelicopterAndTheTaskForceVan() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("212").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("INSERT INTO callsign_schemes SELECT * FROM public.callsign_schemes ON CONFLICT DO NOTHING").update();
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"windenrettung\", \"cost\": 7, \"unlocks\": [\"rth-winde\"], \"bays\": [{\"count\": 2, \"types\": [\"rth-winde\"]}]}, {\"key\": \"eigen\"}]' "
                    + "WHERE key = 'luftrettungsstation'").update();
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"medizinische-task-force\", \"unlocks\": [\"mtf-ktw\"], \"bays\": [{\"count\": 4, \"types\": [\"mtf-ktw\"]}]}]' WHERE key = 'seg-standort'").update();
            old.sql("UPDATE callsign_schemes SET codes_json = '{\"rth\": \"80\", \"rth-winde\": \"81\", \"mtw-seg\": \"5\", \"ith\": \"7\"}' WHERE key = 'HE'").update();
            old.sql("UPDATE callsign_schemes SET codes_json = '{\"rtw\": \"83\"}' WHERE key = 'NW'").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            String same = "SELECT extensions_json = :expected::jsonb FROM building_types WHERE key = :key";
            assertThat(old.sql(same).param("key", "luftrettungsstation").param("expected", "[{\"key\": \"windenrettung\", \"cost\": 7, \"unlocks\": [\"rth-winde\", \"ith-winde\"], "
                    + "\"bays\": [{\"count\": 2, \"types\": [\"rth-winde\", \"ith-winde\"]}]}, {\"key\": \"eigen\"}]").query(Boolean.class).single()).isTrue();
            assertThat(old.sql(same).param("key", "seg-standort").param("expected", "[{\"key\": \"medizinische-task-force\", \"unlocks\": [\"mtf-ktw\", \"mtf-mtw\"], "
                    + "\"bays\": [{\"count\": 4, \"types\": [\"mtf-ktw\"]}, {\"count\": 1, \"types\": [\"mtf-mtw\"]}]}]").query(Boolean.class).single()).isTrue();
            String codes = "SELECT codes_json = :expected::jsonb FROM callsign_schemes WHERE key = :key";
            assertThat(old.sql(codes).param("key", "HE").param("expected", "{\"rth\": \"80\", \"rth-winde\": \"81\", \"mtw-seg\": \"5\", \"ith\": \"7\", \"ith-winde\": \"81\", \"mtf-mtw\": \"5\"}")
                    .query(Boolean.class).single()).isTrue();
            assertThat(old.sql(codes).param("key", "NW").param("expected", "{\"rtw\": \"83\"}").query(Boolean.class).single()).isTrue();
        } finally {
            JdbcClient.create(source).sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V212 gibt der Wasserrettungswache ihre Boote, das Luftkissenboot seinen Platz und allen Ländern die Kennungen. Eigenes bleibt. */
    @Test
    void migrationAddsTheVehiclesOfTheWaterRescueStation() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("211").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "equipment_types");
            old.sql("INSERT INTO callsign_schemes SELECT * FROM public.callsign_schemes ON CONFLICT DO NOTHING").update();
            old.sql("UPDATE equipment_types SET carriers_json = '[\"gw-tus\"]', allowed_building_types_json = '[\"seg-standort\"]', "
                    + "capabilities_json = '{\"roles\": [\"BOOT\"], \"category\": \"Ortsverband\", \"order\": 5110}' WHERE key = 'anh-rtb-1'").update();
            old.sql("UPDATE equipment_types SET capabilities_json = '{\"roles\": [\"BOOT\"], \"category\": \"Eigene\", \"order\": 1}' WHERE key = 'anh-rtb-2'").update();
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"wasserrettung\", \"unlocks\": [\"anh-mrb\"]}, {\"key\": \"eigen\", \"bays\": [{\"count\": 4, \"types\": [\"anh-mrb\"]}]}]' WHERE key = 'feuerwache'").update();
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"wasserwacht\", \"unlocks\": [\"gw-tauchen\"]}]' WHERE key = 'seg-standort'").update();
            old.sql("UPDATE callsign_schemes SET codes_json = '{\"kdow-seg\": \"5\", \"elw-seg\": \"6\", \"elw-wasser\": \"7\"}' WHERE key = 'SH'").update();
            old.sql("UPDATE callsign_schemes SET codes_json = '{\"rtw\": \"83\"}' WHERE key = 'NW'").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            String boat = "SELECT concat_ws(' ', carriers_json, allowed_building_types_json, capabilities_json -> 'roles', capabilities_json ->> 'category', capabilities_json ->> 'order') FROM equipment_types WHERE key = :key";
            assertThat(old.sql(boat).param("key", "anh-rtb-1").query(String.class).single())
                    .isEqualTo("[\"gw-tus\", \"mtw-wasser\"] [\"seg-standort\", \"wasserrettungswache\"] [\"BOOT\", \"SCHLAUCHB\"] Wasserrettung 6005");
            assertThat(old.sql(boat).param("key", "anh-rtb-2").query(String.class).single()).contains("wasserrettungswache").endsWith("[\"BOOT\"] Eigene 1");
            String extensions = "SELECT extensions_json::text FROM building_types WHERE key = :key";
            assertThat(old.sql(extensions).param("key", "feuerwache").query(String.class).single()).contains("\"unlocks\": [\"anh-mrb\", \"anh-luftkissenboot\"]", "\"types\": [\"anh-mrb\", \"anh-luftkissenboot\"]");
            assertThat(old.sql(extensions).param("key", "seg-standort").query(String.class).single()).contains("[\"gw-tauchen\", \"anh-luftkissenboot\"]");
            String codes = "SELECT codes_json = :expected::jsonb FROM callsign_schemes WHERE key = :key";
            assertThat(old.sql(codes).param("key", "SH").param("expected", "{\"kdow-seg\": \"5\", \"elw-seg\": \"6\", \"kdow-wasser\": \"5\", \"elw-wasser\": \"7\"}").query(Boolean.class).single()).isTrue();
            assertThat(old.sql(codes).param("key", "NW").param("expected", "{\"rtw\": \"83\"}").query(Boolean.class).single()).isTrue();
        } finally {
            JdbcClient.create(source).sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V207 ergänzt die neuen Fachabteilungen nur, wo ihre Voraussetzung steht, und lässt laufende Behandlungen stehen. */
    @Test
    void migrationAddsTheNewDepartments() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("206").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"eigene\"}, {\"key\": \"hno\", \"cost\": 7}]' WHERE key = 'krankenhaus'").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            String keys = old.sql("SELECT string_agg((e ->> 'key') || CASE WHEN e ->> 'key' = 'hno' THEN e ->> 'cost' ELSE '' END, ' ' ORDER BY n) FROM building_types, "
                    + "jsonb_array_elements(extensions_json) WITH ORDINALITY x(e, n) WHERE key = 'krankenhaus'").query(String.class).single();
            assertThat(keys).startsWith("eigene hno7 augenheilkunde ").contains(" rehaklinik rehaklinik-2 rehaklinik-3 ", " dialysezentrum ", " lehrkrankenhaus");
            assertThat(keys).as("ohne Intensivstation keine Verbrennungsmedizin und damit kein Verbrennungszentrum")
                    .doesNotContain("verbrennung", "intensivstation-2", "neonatologie", "hybrid-op", "verlegungsdienst-2");
        } finally {
            JdbcClient.create(source).sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V197 gibt die Flughafenfeuerwehr auf jeder Wache frei und hängt vorhandene Angaben zum Gerät an die erste Nachricht des Tickets. */
    @Test
    void migrationFreesTheAirportBrigadeAndMovesMeasurements() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("196").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"eigene\", \"perBuildings\": 4}, {\"key\": \"flughafenfeuerwehr\", \"cost\": 7, \"perBuildings\": 10}]' "
                    + "WHERE key = 'feuerwache'").update();
            old.sql("INSERT INTO users (name, password_hash) VALUES ('Ticket', 'x')").update();
            old.sql("INSERT INTO tickets (user_id, subject, category, tech_json) SELECT id, 'x', 'BUG', '{\"Browser\": \"Test\"}' FROM users").update();
            old.sql("INSERT INTO ticket_messages (ticket_id, author, kind, text) SELECT t.id, 'x', 'PLAYER', m FROM tickets t, unnest(ARRAY['eins', 'zwei']) m").update();
            old.sql("INSERT INTO discord_links (user_id, discord_id, discord_name) SELECT id, 77, 'x' FROM users").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single())
                    .contains("\"perBuildings\": 4", "\"cost\": 7").doesNotContain("\"perBuildings\": 10");
            assertThat(old.sql("SELECT count(tech_json) || max(tech_json ->> 'Browser') FROM ticket_messages").query(String.class).single()).isEqualTo("1Test");
            old.sql("DELETE FROM discord_links").update();
            assertThat(old.sql("SELECT count(*) FROM discord_leftovers WHERE kind = 'MEMBER' AND discord_id = 77").query(Integer.class).single()).isEqualTo(1);
        } finally {
            JdbcClient.create(source).sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V196 bietet die Tieflader für Bagger an und stellt laufende Baupläne um, eigene Erweiterungen des Teams bleiben. */
    @Test
    void migrationPutsExcavatorsOnLowLoaders() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("195").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "vehicle_types");
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"eigene\", \"unlocks\": [\"thw-schreitbagger\"], \"bays\": [{\"count\": 1, \"types\": [\"thw-kettenbagger\"]}]}, "
                    + "{\"key\": \"thw-anhaenger-stellplatz-1\", \"bays\": [{\"count\": 1, \"types\": [\"thw-anh-schlb\"]}]}]' WHERE key = 'thw-ortsverband'").update();
            old.sql("INSERT INTO equipment_types (key, name, short_name, kind, cost, size, carriers_json, capabilities_json, min_crew, required_trainings_json, "
                    + "allowed_building_types_json, active) VALUES ('thw-anh-schreitbagger', 'x', 'x', 'TRAILER', 5, 0, '[]', '{}', 0, '[]', '[]', false)").update();
            old.sql("INSERT INTO users (name, email, password_hash) VALUES ('x', 'x@example.org', 'x')").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom) SELECT u.id, t.id, 'OV', ST_SetSRID(ST_MakePoint(11, 50), 4326)::geography "
                    + "FROM users u, building_types t WHERE t.key = 'thw-ortsverband'").update();
            old.sql("INSERT INTO blueprints (user_id, building_id, keep, content_json) SELECT user_id, id, 0, '{\"items\": [{\"key\": \"stapler-logvg\"}, {\"key\": \"gkw\"}]}' FROM buildings").update();
            old.sql("INSERT INTO aao_presets (user_id, name, color, requirements_json, sort) SELECT id, 'x', '#fff', '[{\"kind\": \"type\", \"key\": \"gkw\", \"count\": 1, "
                    + "\"or\": [{\"kind\": \"type\", \"key\": \"thw-kettenbagger\"}]}, {\"kind\": \"type\", \"key\": \"stapler-logvg\", \"count\": 2}]', 0 FROM users").update();

            Flyway.configure().dataSource(source).schemas(schema).target("196").load().migrate();

            assertThat(old.sql("SELECT active || ' ' || cost || ' ' || (capabilities_json ->> 'carries') FROM equipment_types").query(String.class).single()).isEqualTo("true 46000 thw-schreitbagger");
            assertThat(old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'thw-ortsverband'").query(String.class).single())
                    .contains("[\"thw-schreitbagger\", \"thw-anh-schreitbagger\"]", "[\"thw-kettenbagger\", \"thw-anh-kettenbagger\"]",
                            "[\"thw-anh-schlb\", \"thw-anh-schreitbagger\", \"thw-anh-kettenbagger\"]");
            assertThat(old.sql("SELECT content_json::text FROM blueprints").query(String.class).single()).contains("thw-anh-stapler", "gkw").doesNotContain("stapler-logvg");
            assertThat(old.sql("SELECT requirements_json::text FROM aao_presets").query(String.class).single()).contains("\"key\": \"gkw\", \"kind\": \"type\"",
                    "\"key\": \"KETTENBAGGER\", \"kind\": \"role\"", "\"key\": \"STAPLER\", \"kind\": \"role\", \"count\": 2");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V64 lässt vorhandene Einsätze das THW nachfordern, nur nicht, wo das Team die Vorlage selbst gestaltet hat. */
    @Test
    void migrationLetsMissionsCallTheThw() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("63").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "mission_templates");
            old.sql("UPDATE mission_templates SET reinforcements_json = '[]'").update();
            old.sql("INSERT INTO content_versions (kind, key, data_json, admin_name) VALUES ('mission-templates', 'h2-graben', '{}', 'x')").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            // Dasselbe wie in den Vorlagen für neue Datenbanken.
            assertThat(old.sql("SELECT m.key FROM mission_templates m JOIN public.mission_templates p ON p.key = m.key "
                    + "WHERE m.reinforcements_json::text LIKE '%\"GKW\"%' OR m.reinforcements_json::text LIKE '%\"MZGW\"%'").query(String.class).list())
                    .hasSize(11).contains("gg-gasexplosion", "gl-hochwasser-ortschaft").doesNotContain("h2-graben");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V22 entfernt die Preise in der zweiten Währung und begrenzt Bauzeiten auf zwölf Stunden, auch laufende. */
    @Test
    void migrationRemovesTheSecondCurrencyAndShortensConstruction() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("21").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            String extensions = "[{\"key\": \"a\", \"cost\": 1, \"minutes\": 7200, \"premium\": 5}, "
                    + "{\"key\": \"b\", \"cost\": 2, \"minutes\": 9000}, {\"key\": \"c\", \"cost\": 3, \"minutes\": 45}]";
            old.sql("UPDATE building_types SET extensions_json = :e::jsonb WHERE key = 'krankenhaus'")
                    .param("e", extensions).update();
            old.sql("INSERT INTO content_versions (kind, key, data_json, admin_name) VALUES ('building-types', "
                    + "'krankenhaus', jsonb_build_object('data', jsonb_build_object('extensions', :e::jsonb)), 'x')")
                    .param("e", extensions).update();
            old.sql("INSERT INTO game_settings VALUES ('feature.premium', 'true')").update();
            old.sql("INSERT INTO users (name, email, password_hash, credits) VALUES ('alt', 'alt@example.org', 'x', 7)")
                    .update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom, staffed) SELECT (SELECT id FROM users), id, "
                    + "'Klinik', ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography, true FROM building_types "
                    + "WHERE key = 'krankenhaus'").update();
            old.sql("INSERT INTO constructions (building_id, kind, key, started_at, ends_at) SELECT id, 'EXTENSION', k, now(), "
                    + "now() + h * interval '1 hour' FROM buildings, (VALUES ('a', 168), ('b', 2)) AS v (k, h)").update();
            old.sql("INSERT INTO jobs (type, ref_id, run_at) SELECT 'building.construction', id, ends_at FROM constructions")
                    .update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT string_agg(concat_ws(' ', e ->> 'key', e ->> 'cost', e ->> 'minutes', e ->> 'premium'), ', ') "
                    + "FROM building_types, jsonb_array_elements(extensions_json) e WHERE building_types.key = 'krankenhaus'" + NOT_CLINIC)
                    .query(String.class).single()).isEqualTo("hubschrauberlandeplatz 60000 240, a 1 480, b 2 720, c 3 45, "
                    + "rettungswache 60000 120, rettungswache-ausbau 45000 180, kinderrettung 70000 180");
            assertThat(old.sql("SELECT count(*) FROM building_types WHERE jsonb_path_exists(extensions_json, "
                    + "'$[*] ? (@.minutes > 720 || exists (@.premium))')").query(Long.class).single()).isZero();
            assertThat(old.sql("SELECT data_json::text FROM content_versions").query(String.class).single())
                    .contains("\"c\"").doesNotContain("premium");
            assertThat(old.sql("SELECT round(extract(epoch FROM j.run_at - c.started_at) / 3600)::int FROM constructions c "
                    + "JOIN jobs j ON j.ref_id = c.id AND j.run_at = c.ends_at ORDER BY c.key").query(Integer.class).list())
                    .containsExactly(12, 2);
            assertThat(old.sql("SELECT count(*) FROM game_settings").query(Long.class).single()).isZero();
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V6 läuft auf einer Datenbank mit Spielstand. Dafür entsteht ein eigenes Schema im Stand V5. */
    @Test
    void migrationToAlliancesKeepsExistingData() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("5").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            old.sql("INSERT INTO users (name, email, password_hash, credits) VALUES ('alt', 'alt@example.org', 'x', 7)")
                    .update();
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "trainings");
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom, staffed) SELECT (SELECT id FROM users), "
                    + "id, 'Alte Schule', ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography, true "
                    + "FROM building_types WHERE key = 'feuerwehrschule'").update();
            old.sql("INSERT INTO courses (user_id, building_id, training_id, ends_at) SELECT user_id, id, "
                    + "(SELECT min(id) FROM trainings), now() FROM buildings").update();
            old.sql("INSERT INTO mission_templates (key, keyword, description, org, requirements_json, "
                    + "duration_seconds, credits, location_types_json) "
                    + "VALUES ('alt', 'Alt', 'Alt', 'fire', '[]', 1, 1, '[]')").update();
            old.sql("INSERT INTO missions (user_id, org, keyword, description, requirements_json, credits, "
                    + "duration_seconds, geom, address, work_remaining_ms, created_at) SELECT id, 'fire', 'Alt', "
                    + "'Alt', '[]', 1, 1, ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography, 'x', 1, now() "
                    + "FROM users").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT count(*) FROM buildings WHERE user_id IS NOT NULL AND alliance_id IS NULL")
                    .query(Long.class).single()).isEqualTo(1);
            assertThat(old.sql("SELECT count(*) FROM missions WHERE alliance_id IS NULL AND NOT major AND state = 'OPEN'")
                    .query(Long.class).single()).isEqualTo(1);
            assertThat(old.sql("SELECT count(*) FROM mission_templates WHERE NOT major").query(Long.class).single())
                    .isEqualTo(1);
            assertThat(old.sql("SELECT credits FROM users").query(Long.class).single()).isEqualTo(7);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> old.sql("UPDATE buildings SET user_id = NULL")
                    .update()).hasMessageContaining("buildings_owner_ck");
            // Der Lehrgang überlebt jetzt den Abriss seiner Schule.
            old.sql("DELETE FROM buildings").update();
            assertThat(old.sql("SELECT count(*) FROM courses WHERE building_id IS NULL").query(Long.class).single())
                    .isEqualTo(1);
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V27 besetzt bestehende Ortsverbände ehrenamtlich und plant ihre Dienste. Verbandsgebäude bleiben, wie sie sind. */
    @Test
    void migrationMakesTheThwVolunteers() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("26").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("INSERT INTO users (name, email, password_hash, credits) VALUES ('alt', 'alt@example.org', 'x', 7)")
                    .update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom, staffed) SELECT (SELECT id FROM users), id, key, "
                    + "ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography, true FROM building_types "
                    + "WHERE key IN ('thw-ortsverband', 'polizeirevier')").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT name FROM buildings WHERE volunteer").query(String.class).list())
                    .containsExactly("thw-ortsverband");
            assertThat(old.sql("SELECT count(*) FROM jobs j JOIN buildings b ON b.id = j.ref_id WHERE j.type = 'station.duty' "
                    + "AND b.volunteer AND j.unique_key = 'station.duty:' || b.id").query(Long.class).single()).isEqualTo(1);
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V32 gibt jedem gewählten Wochentag die bisherige Dienstzeit. */
    @Test
    void migrationKeepsDutyHours() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("31").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "vehicle_types");
            old.sql("INSERT INTO users (name, email, password_hash, credits) VALUES ('alt', 'alt@example.org', 'x', 7)").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom) SELECT (SELECT id FROM users), min(id), 'Wache', "
                    + "ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography FROM building_types").update();
            old.sql("INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, geom, duty_from, duty_to, duty_days) "
                    + "SELECT b.user_id, b.id, (SELECT min(id) FROM vehicle_types), 'KTW', 2, 2, b.geom, '06:00'::time, '16:45'::time, '{6,1}'::int[] "
                    + "FROM buildings b UNION ALL SELECT b.user_id, b.id, (SELECT min(id) FROM vehicle_types), 'RTW', 2, 2, b.geom, "
                    + "NULL, NULL, NULL FROM buildings b").update();

            Flyway.configure().dataSource(source).schemas(schema).load().migrate();

            assertThat(old.sql("SELECT duty_json = '{\"days\": [{\"day\": 1, \"from\": \"06:00\", \"to\": \"16:45\"}, "
                    + "{\"day\": 6, \"from\": \"06:00\", \"to\": \"16:45\"}]}' FROM vehicles WHERE callsign = 'KTW'")
                    .query(Boolean.class).single()).isTrue();
            assertThat(old.sql("SELECT duty_json IS NULL FROM vehicles WHERE callsign = 'RTW'").query(Boolean.class).single()).isTrue();
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V120 ergänzt Freischaltungen und Plätze, ohne zu überschreiben, was das Team im Editor geändert hat. */
    @Test
    void migrationAddsContainersAndKeepsTheTeamsChanges() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("119").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "mission_templates");
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'thw-ortsverband'").param("own", """
                    [{"key": "geruestsystem", "name": "Eigener Name", "price": 5, "unlocks": ["thw-anh-egs", "eigenes"],
                      "bays": [{"count": 1, "types": ["thw-anh-egs"]}, {"count": 2, "types": ["eigenes"]}]},
                     {"key": "eigene-erweiterung", "name": "Bleibt"}]""").update();
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'polizeirevier'")
                    .param("own", "[{\"key\": \"gueterverkehr\", \"countsAs\": \"eigenes-gebaeude\"}]").update();
            old.sql("UPDATE building_types SET extensions_json = '[{\"key\": \"notfallmanager\"}]' WHERE key = 'feuerwache'").update();
            old.sql("UPDATE mission_templates SET unlock_json = '{\"buildings\": {\"polizeirevier\": 1}}' WHERE key = 'pol64-balm-lenkzeiten'").update();
            old.sql("UPDATE mission_templates SET unlock_json = '{\"buildings\": {\"polizeirevier\": 7}}' WHERE key = 'pol64-balm-fahrerkarte'").update();

            Flyway.configure().dataSource(source).schemas(schema).target("147").load().migrate();

            String same = "SELECT extensions_json = :expected::jsonb FROM building_types WHERE key = :key";
            assertThat(old.sql(same).param("key", "thw-ortsverband").param("expected", """
                    [{"key": "geruestsystem", "name": "Eigener Name", "price": 5, "unlocks": ["eigenes", "thw-ab-egs"],
                      "bays": [{"count": 2, "types": ["eigenes"]}, {"count": 1, "types": ["thw-ab-egs"]}]},
                     {"key": "eigene-erweiterung", "name": "Bleibt"}]""").query(Boolean.class).single()).isTrue();
            assertThat(old.sql(same).param("key", "polizeirevier").param("expected", "[{\"key\": \"gueterverkehr\", \"countsAs\": \"eigenes-gebaeude\"}]")
                    .query(Boolean.class).single()).isTrue();
            assertThat(old.sql(same).param("key", "feuerwache").param("expected", "[{\"key\": \"notfallmanager\", \"countsAs\": \"notfallmanagement-bahn\"}]")
                    .query(Boolean.class).single()).isTrue();
            String unlock = "SELECT unlock_json = :expected::jsonb FROM mission_templates WHERE key = :key";
            assertThat(old.sql(unlock).param("key", "pol64-balm-lenkzeiten").param("expected", "{\"buildings\": {\"balm-kontrollstelle\": 1}}")
                    .query(Boolean.class).single()).isTrue();
            assertThat(old.sql(unlock).param("key", "pol64-balm-fahrerkarte").param("expected", "{\"buildings\": {\"polizeirevier\": 7}}")
                    .query(Boolean.class).single()).isTrue();
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V132 nimmt Abrollbehälter zurück, die es beim THW nicht gibt, und erstattet sie. */
    @Test
    void removedContainersAreRefunded() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("131").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "vehicle_types");
            copyFromPublic(old, schema, "equipment_types");
            old.sql("UPDATE equipment_types SET key = 'thw-ab-pumpe', cost = 38000 WHERE key = 'thw-ab-hochwasser'").update();
            old.sql("UPDATE equipment_types SET name = 'Abrollbehälter Netzersatzanlage 400 kVA' WHERE key = 'thw-ab-nea'").update();
            old.sql("UPDATE equipment_types SET name = 'Unser Licht' WHERE key = 'thw-ab-licht'").update();
            old.sql("UPDATE vehicle_types SET capabilities_json = jsonb_set(capabilities_json, '{roles}', '[\"GWL\"]') WHERE key = 'mlw-4-logvg'").update();
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'thw-ortsverband'").param("own", """
                    [{"key": "tz1-notversorgung"}, {"key": "tz1-zugtrupp"}, {"key": "fachgruppe-wasserschaden", "unlocks": ["mlw-4", "thw-ab-pumpe"],
                      "bays": [{"count": 3, "types": ["mlw-4"]}, {"count": 1, "types": ["thw-ab-pumpe"]},
                               {"count": 2, "types": ["thw-ab-mulde", "thw-ab-bagger"]}]}]""").update();
            old.sql("INSERT INTO users (name, email, password_hash, credits) VALUES ('alt', 'alt@example.org', 'x', 7), ('neu', 'neu@example.org', 'x', 7)").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom) SELECT (SELECT id FROM users WHERE name = 'alt'), id, 'OV', "
                    + "ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography FROM building_types WHERE key = 'thw-ortsverband'").update();
            for (String key : List.of("thw-ab-pumpe", "thw-ab-pumpe", "thw-ab-mulde")) {
                old.sql("INSERT INTO equipment (user_id, building_id, type_id) SELECT b.user_id, b.id, t.id FROM buildings b, equipment_types t WHERE t.key = :key")
                        .param("key", key).update();
            }
            // Einer war im Angebot, vom anderen gibt es keine Buchung mehr.
            old.sql("INSERT INTO transactions (user_id, amount, balance_after, reason, ref_type, ref_id) SELECT user_id, -30000, 7, 'Kauf', 'equipment', min(id) "
                    + "FROM equipment GROUP BY user_id").update();

            Flyway.configure().dataSource(source).schemas(schema).target("175").load().migrate();

            assertThat(old.sql("SELECT credits FROM users ORDER BY name").query(Long.class).list()).containsExactly(68_007L, 7L);
            assertThat(old.sql("SELECT amount || ' ' || balance_after FROM transactions WHERE ref_type = 'refund'").query(String.class).list()).containsExactly("68000 68007");
            assertThat(old.sql("SELECT t.key FROM equipment e JOIN equipment_types t ON t.id = e.type_id").query(String.class).list()).containsExactly("thw-ab-mulde");
            assertThat(old.sql("SELECT active FROM equipment_types WHERE key = 'thw-ab-pumpe'").query(Boolean.class).single()).isFalse();
            assertThat(old.sql("SELECT name FROM equipment_types WHERE key IN ('thw-ab-nea', 'thw-ab-licht') ORDER BY key").query(String.class).list())
                    .containsExactly("Unser Licht", "Abrollbehälter Strom 250 kVA");
            assertThat(old.sql("SELECT extensions_json -> 2 = :expected::jsonb AND extensions_json -> 3 ->> 'key' = 'fachgruppe-oelschaden' FROM building_types "
                    + "WHERE key = 'thw-ortsverband'").param("expected", """
                    {"key": "fachgruppe-wasserschaden", "unlocks": ["mlw-4", "thw-ab-hochwasser"],
                      "bays": [{"count": 3, "types": ["mlw-4"]}, {"count": 2, "types": ["thw-ab-mulde"]}, {"count": 1, "types": ["thw-ab-hochwasser"]}]}""").query(Boolean.class).single()).isTrue();
            assertThat(old.sql("SELECT capabilities_json -> 'roles' = '[\"GWL\", \"KRAFTSTOFF\"]' FROM vehicle_types WHERE key = 'mlw-4-logvg'")
                    .query(Boolean.class).single()).isTrue();
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V148 ergänzt den THW-Ortsverband. Vom Team selbst angelegte Ausbauten bleiben, wie sie sind. */
    @Test
    void reliefStationsGetTheNewUnitsOnce() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("147").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            copyFromPublic(old, schema, "vehicle_types");
            copyFromPublic(old, schema, "equipment_types");
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'thw-ortsverband'").param("own", """
                    [{"key": "tz1-notversorgung"}, {"key": "tz1-zugtrupp"}, {"key": "fachgruppe-raeumen", "unlocks": ["lkw-k9"], "bays": [{"count": 1, "types": ["lkw-k9"]}]},
                     {"key": "abstuetzsystem-holz", "name": "Unser Holz"}]""").update();
            old.sql("UPDATE equipment_types SET carriers_json = '[\"mzgw\"]' WHERE key = 'thw-anh-schlb'").update();
            old.sql("UPDATE vehicle_types SET radio_code = '79/56' WHERE key = 'tauchkraftwagen'").update();

            Flyway.configure().dataSource(source).schemas(schema).target("175").load().migrate();

            assertThat(old.sql("SELECT x ->> 'key' FROM building_types, jsonb_array_elements(extensions_json) WITH ORDINALITY e(x, n) WHERE key = 'thw-ortsverband' ORDER BY n")
                    .query(String.class).list()).containsExactly("tz1-notversorgung", "tz1-zugtrupp", "fachgruppe-raeumen", "abstuetzsystem-holz", "fachgruppe-bergungstauchen", "oertliche-gefahrenabwehr");
            assertThat(old.sql("SELECT extensions_json -> 2 ->> 'unlocks' || (extensions_json -> 3 ->> 'name') FROM building_types WHERE key = 'thw-ortsverband'").query(String.class).single())
                    .isEqualTo("[\"lkw-k9\", \"thw-kettenbagger\", \"thw-anh-tieflader\"]Unser Holz");
            assertThat(old.sql("SELECT carriers_json::text FROM equipment_types WHERE key = 'thw-anh-schlb'").query(String.class).single()).isEqualTo("[\"mzgw\", \"tauchkraftwagen\"]");
            assertThat(old.sql("SELECT radio_code FROM vehicle_types WHERE key = 'tauchkraftwagen'").query(String.class).single()).isEqualTo("73/56, 79/56");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V151 ergänzt nur die eingebauten Ausbauten der Feuerwache, eigene Plätze des Teams bleiben, wie sie sind. */
    @Test
    void fireStationsGetTheNewContainers() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("150").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'feuerwache'").param("own", """
                    [{"key": "bahnrettung", "unlocks": ["ab-schiene"]}, {"key": "abroll-stellplatz-1", "bays": [{"count": 1, "types": ["wlf"]}, {"count": 3, "types": ["ab-ruest"]}]},
                     {"key": "anhaenger-stellplatz-1", "bays": [{"count": 1, "types": ["anh-schlauch"]}]}, {"key": "eigen", "name": "Unser Ausbau"}]""").update();
            Flyway.configure().dataSource(source).schemas(schema).target("151").load().migrate();
            String json = old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single();
            assertThat(json).contains("[\"ab-schiene\", \"uhf\", \"ab-strab\"]", "{\"count\": 1, \"types\": [\"uhf\"]}", "{\"count\": 1, \"types\": [\"wlf\"]}",
                    "{\"count\": 3, \"types\": [\"ab-ruest\", \"ab-strab\", \"ab-pumpen\"", "[\"anh-schlauch\", \"anh-kippmulde\", \"anh-mks\"]");
            assertThat(old.sql("SELECT extensions_json -> 3 = '{\"key\": \"eigen\", \"name\": \"Unser Ausbau\"}' FROM building_types WHERE key = 'feuerwache'").query(Boolean.class).single()).isTrue();
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V156 stellt den neuen Anhänger nur dorthin, wo die eingebauten Anhänger stehen. */
    @Test
    void fireStationsGetTheTrailerForFloods() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("155").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'feuerwache'").param("own", """
                    [{"key": "anhaenger-stellplatz-1", "bays": [{"count": 1, "types": ["anh-schlauch"]}, {"count": 2, "types": ["wlf"]}]}, {"key": "eigen", "name": "Unser Ausbau"}]""").update();
            Flyway.configure().dataSource(source).schemas(schema).target("156").load().migrate();
            String json = old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single();
            assertThat(json).contains("[\"anh-schlauch\", \"anh-wassergefahren\"]", "{\"count\": 2, \"types\": [\"wlf\"]}", "{\"key\": \"eigen\", \"name\": \"Unser Ausbau\"}");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V172 richtet Preis und Bauzeit der neuen Stufen nach der ersten und lässt eigene Erweiterungen des Teams in Ruhe. */
    @Test
    void theComplexGrowsInStages() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("171").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'feuerwache'").param("own", """
                    [{"key": "gebaeudekomplex", "name": "Anbau", "cost": 1000, "minutes": 100, "slots": 15, "flexible": true, "unlocks": ["ab-bau"]}, {"key": "eigen", "name": "Unser Ausbau"}]""").update();
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'rettungswache'").param("own", """
                    [{"key": "gebaeudekomplex", "name": "Anbau", "cost": 1000}, {"key": "gebaeudekomplex-3", "name": "Unser Platz"}]""").update();
            old.sql("UPDATE building_types SET extensions_json = '[]' WHERE key = 'ftz'").update();
            Flyway.configure().dataSource(source).schemas(schema).target("172").load().migrate();
            String keys = "SELECT e ->> 'key' FROM building_types t, jsonb_array_elements(extensions_json) WITH ORDINALITY AS x (e, i) WHERE t.key = :key ORDER BY i";
            assertThat(old.sql(keys).param("key", "feuerwache").query(String.class).list())
                    .containsExactly("gebaeudekomplex", "gebaeudekomplex-2", "gebaeudekomplex-3", "gebaeudekomplex-4", "gebaeudekomplex-5", "gebaeudekomplex-6", "eigen");
            assertThat(old.sql(keys).param("key", "rettungswache").query(String.class).list()).containsExactly("gebaeudekomplex", "gebaeudekomplex-3");
            assertThat(old.sql(keys).param("key", "ftz").query(String.class).list()).isEmpty();
            assertThat(old.sql("SELECT (extensions_json -> 0)::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single())
                    .contains("\"name\": \"Anbau\"", "\"series\": \"Gebäudekomplex\"", "\"unlocks\": [\"ab-bau\"]");
            assertThat(old.sql("SELECT (extensions_json -> 2)::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single())
                    .contains("\"cost\": 2000", "\"minutes\": 100", "\"slots\": 20", "\"personnel\": 60", "\"flexible\": true", "\"requires\": [\"gebaeudekomplex-2\"]");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V169 nimmt für die neuen Stufen, was das Team bei der letzten eingestellt hat. V170 schenkt vorhandenen Krankenhäusern den Landeplatz. */
    @Test
    void stationsGetMorePlacesAndHospitalsTheirPad() {
        String schema = "upgrade_" + uniqueName();
        var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
        try {
            Flyway.configure().dataSource(source).schemas(schema).target("168").load().migrate();
            JdbcClient old = JdbcClient.create(source);
            copyFromPublic(old, schema, "building_types");
            old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'feuerwache'").param("own", """
                    [{"key": "anhaenger-stellplatz-2", "name": "Platz", "series": "Hof", "cost": 1000, "minutes": 100, "bays": [{"count": 1, "types": ["anh-schlauch"]}]},
                     {"key": "anhaenger-stellplatz-4", "name": "Unser Platz"}, {"key": "eigen", "name": "Unser Ausbau"}]""").update();
            old.sql("UPDATE building_types SET extensions_json = '[]' WHERE key IN ('ftz', 'krankenhaus')").update();
            old.sql("UPDATE building_types SET properties_json = '{\"beds\": 5}' WHERE key = 'rettungswache'").update();
            old.sql("INSERT INTO users (name, password_hash) VALUES ('Alt', 'x')").update();
            old.sql("INSERT INTO buildings (user_id, type_id, name, geom, extensions_json) SELECT u.id, t.id, t.key, ST_SetSRID(ST_MakePoint(13, 52), 4326)::geography, "
                    + "'[\"urologie\"]' FROM users u, building_types t WHERE t.key IN ('krankenhaus', 'feuerwache')").update();
            Flyway.configure().dataSource(source).schemas(schema).target("170").load().migrate();
            assertThat(old.sql("SELECT e ->> 'key' FROM building_types, jsonb_array_elements(extensions_json) e WHERE building_types.key = 'feuerwache'").query(String.class).list())
                    .containsExactly("anhaenger-stellplatz-2", "anhaenger-stellplatz-3", "anhaenger-stellplatz-5", "anhaenger-stellplatz-6", "anhaenger-stellplatz-4", "eigen");
            assertThat(old.sql("SELECT (extensions_json -> 1)::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single())
                    .contains("\"cost\": 2000", "\"minutes\": 200", "\"series\": \"Hof\"", "\"count\": 2", "\"requires\": [\"anhaenger-stellplatz-2\"]");
            assertThat(old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'ftz'").query(String.class).single()).isEqualTo("[]");
            assertThat(old.sql("SELECT key FROM building_types WHERE properties_json @> '{\"helipad\": true}' ORDER BY key").query(String.class).list())
                    .containsExactly("bundeswehrkrankenhaus", "rettungswache");
            assertThat(old.sql("SELECT extensions_json::text FROM buildings ORDER BY name").query(String.class).list())
                    .containsExactly("[\"urologie\"]", "[\"urologie\", \"hubschrauberlandeplatz\"]");
        } finally {
            db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
        }
    }

    /** V176 gibt dem Ortsverband Anhänger-Stellplätze für alle Anhänger, die dort schon feste Plätze haben, und lässt eigene des Teams in Ruhe. */
    @Test
    void theReliefStationGetsPlacesForTrailers() {
        for (boolean own : List.of(false, true)) {
            String schema = "upgrade_" + uniqueName();
            var source = new DriverManagerDataSource(url + "?currentSchema=" + schema + ",public", username, password);
            try {
                Flyway.configure().dataSource(source).schemas(schema).target("175").load().migrate();
                JdbcClient old = JdbcClient.create(source);
                copyFromPublic(old, schema, "building_types");
                copyFromPublic(old, schema, "equipment_types");
                old.sql("UPDATE building_types SET extensions_json = :own::jsonb WHERE key = 'thw-ortsverband'").param("own", """
                        [{"key": "gebaeudekomplex", "name": "Anbau"}, {"key": "gebaeudekomplex-2", "name": "Anbau 2"},
                         {"key": "%s", "name": "Eigen", "bays": [{"count": 1, "types": ["mzgw"]}, {"count": 1, "types": ["thw-anh-nea-50", "thw-anh-dle"]}]},
                         {"key": "zwei", "name": "Noch eine", "bays": [{"count": 1, "types": ["thw-anh-dle", "thw-ab-licht"]}]}]""".formatted(own ? "thw-anhaenger-stellplatz-9" : "eigen")).update();
                String before = old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single();
                Flyway.configure().dataSource(source).schemas(schema).target("176").load().migrate();
                List<String> keys = old.sql("SELECT e ->> 'key' FROM building_types t, jsonb_array_elements(extensions_json) WITH ORDINALITY AS x (e, i) WHERE t.key = 'thw-ortsverband' ORDER BY i")
                        .query(String.class).list();
                if (own) {
                    assertThat(keys).containsExactly("gebaeudekomplex", "gebaeudekomplex-2", "thw-anhaenger-stellplatz-9", "zwei");
                    continue;
                }
                assertThat(keys).containsExactly("gebaeudekomplex", "gebaeudekomplex-2", "thw-anhaenger-stellplatz-1", "thw-anhaenger-stellplatz-2", "thw-anhaenger-stellplatz-3",
                        "thw-anhaenger-stellplatz-4", "thw-anhaenger-stellplatz-5", "thw-anhaenger-stellplatz-6", "eigen", "zwei");
                assertThat(old.sql("SELECT (extensions_json -> 2)::text FROM building_types WHERE key = 'thw-ortsverband'").query(String.class).single())
                        .contains("\"cost\": 75000", "\"minutes\": 300", "\"count\": 1", "\"types\": [\"thw-anh-dle\", \"thw-anh-nea-50\"]").doesNotContain("requires");
                assertThat(old.sql("SELECT (extensions_json -> 4)::text FROM building_types WHERE key = 'thw-ortsverband'").query(String.class).single())
                        .contains("\"cost\": 150000", "\"minutes\": 600", "\"count\": 2", "\"requires\": [\"thw-anhaenger-stellplatz-2\"]", "\"name\": \"Anhänger-Stellplätze 3\"");
                assertThat(old.sql("SELECT extensions_json::text FROM building_types WHERE key = 'feuerwache'").query(String.class).single()).isEqualTo(before);
            } finally {
                db.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
            }
        }
    }
}
