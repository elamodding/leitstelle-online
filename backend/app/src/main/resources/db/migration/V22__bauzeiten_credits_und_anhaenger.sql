-- Kein Bau dauert mehr länger als zwölf Stunden. Bisher waren es bei Erweiterungen bis zu sieben Tage.
UPDATE building_types SET extensions_json = (
    SELECT jsonb_agg(CASE WHEN (e.item ->> 'minutes')::numeric > 720
        THEN jsonb_set(e.item, '{minutes}', to_jsonb(CASE e.item ->> 'minutes'
            WHEN '7200' THEN 480 WHEN '4320' THEN 300 WHEN '2880' THEN 180 ELSE 720 END)) ELSE e.item END ORDER BY e.n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e (item, n))
WHERE jsonb_path_exists(extensions_json, '$[*] ? (@.minutes > 720)');

-- Laufende Bauarbeiten enden ebenfalls spätestens zwölf Stunden nach ihrem Beginn.
UPDATE constructions SET ends_at = started_at + interval '12 hours' WHERE ends_at > started_at + interval '12 hours';
UPDATE jobs j SET run_at = c.ends_at FROM constructions c
WHERE j.type = 'building.construction' AND j.ref_id = c.id AND j.run_at > c.ends_at;

-- Alles im Spiel kostet nur noch Credits. Preise in der zweiten Währung und deren Schalter entfallen, auch in früheren
-- Versionen der Gebäudetypen, sonst ließen sie sich nicht mehr zurückholen. Die Spalten premium_currency, premium_until
-- und premium_paid bleiben unbenutzt stehen, damit kein Guthaben verloren geht.
UPDATE building_types SET extensions_json = (
    SELECT jsonb_agg(e.item - 'premium' ORDER BY e.n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e (item, n))
WHERE jsonb_path_exists(extensions_json, '$[*].premium');

UPDATE content_versions SET data_json = jsonb_set(data_json, '{data,extensions}', (
    SELECT jsonb_agg(e.item - 'premium' ORDER BY e.n)
    FROM jsonb_array_elements(data_json -> 'data' -> 'extensions') WITH ORDINALITY AS e (item, n)))
WHERE kind = 'building-types' AND jsonb_path_exists(data_json, '$.data.extensions[*].premium');

DELETE FROM game_settings WHERE key = 'feature.premium';

-- Boote auf Anhängern sind keine eigenen Fahrzeuge mehr. Vorhandene Gespanne werden zu Zugfahrzeug und Anhänger, auch
-- mitten im Einsatz. In neuen Datenbanken gibt es noch keine Fahrzeugtypen, dort legt der SeedLoader alles an.
INSERT INTO vehicle_types (key, name, short_name, org, min_crew, max_crew, radio_code, required_trainings_json,
    capabilities_json, speed_factor, cost, allowed_building_types_json, icon)
SELECT 'zf-see', 'Zugfahrzeug Seenotrettung', 'ZF-See', 'sea', 3, 6, '81', '[]', '{"roles": []}', 0.9, 17000,
    '["seenotrettungsstation"]', 'truck'
WHERE EXISTS (SELECT 1 FROM vehicle_types WHERE key = 'srb-gespann')
ON CONFLICT (key) DO NOTHING;

INSERT INTO equipment_types (key, name, short_name, kind, cost, size, carriers_json, capabilities_json, min_crew,
    required_trainings_json, allowed_building_types_json)
SELECT key, name, short_name, 'TRAILER', cost, 0, carriers::jsonb, capabilities::jsonb, min_crew, trainings::jsonb,
    buildings::jsonb
FROM (VALUES
    ('anh-mzb', 'Mehrzweckboot auf Anhänger', 'Anh MZB', 11000, '["gw-wasserrettung", "gw-taucher", "gw-tauchen"]',
     '{"roles": ["BOOT", "MZB"], "category": "Wasserrettung", "order": 6003}', 0, '[{"key": "bootsfuehrer", "count": 1}]',
     '["feuerwache", "wasserrettungswache"]'),
    ('anh-srb', 'Seenotrettungsboot auf Anhänger', 'Anh SRB', 13000, '["zf-see", "kuestenfahrzeug"]',
     '{"roles": ["SRB"]}', 0, '[]', '["seenotrettungsstation"]'),
    ('anh-srb-schwer', 'Schweres Seenotrettungsboot auf Anhänger', 'Anh SRB-S', 39000, '["zf-see"]',
     '{"roles": ["SRBS", "SRB"]}', 0, '[{"key": "seenot-bootsfuehrung", "count": 2}]', '["seenotrettungsstation"]')
) AS n (key, name, short_name, cost, carriers, capabilities, min_crew, trainings, buildings)
WHERE EXISTS (SELECT 1 FROM vehicle_types WHERE key = 'srb-gespann')
ON CONFLICT (key) DO UPDATE SET
    carriers_json = equipment_types.carriers_json || (SELECT coalesce(jsonb_agg(c), '[]')
        FROM jsonb_array_elements(excluded.carriers_json) c WHERE NOT equipment_types.carriers_json @> c),
    allowed_building_types_json = equipment_types.allowed_building_types_json || (SELECT coalesce(jsonb_agg(b), '[]')
        FROM jsonb_array_elements(excluded.allowed_building_types_json) b
        WHERE NOT equipment_types.allowed_building_types_json @> b);

-- Feuerwachen brauchen für den Anhänger einen eigenen Platz. Wer schon ein Boot hatte, bekommt ihn geschenkt.
WITH boats AS (
    SELECT v.building_id, count(*) AS n FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id
    WHERE t.key = 'mzb-gespann' GROUP BY v.building_id)
UPDATE buildings b SET extensions_json = b.extensions_json || (
    SELECT coalesce(jsonb_agg(p.key), '[]') FROM (
        SELECT x.key FROM (VALUES ('anhaenger-stellplatz-1'), ('anhaenger-stellplatz-2')) AS x (key)
        WHERE NOT b.extensions_json @> to_jsonb(x.key)
            AND bt.extensions_json @> jsonb_build_array(jsonb_build_object('key', x.key))
            AND NOT EXISTS (SELECT 1 FROM constructions c WHERE c.building_id = b.id AND c.key = x.key)
        ORDER BY x.key LIMIT boats.n) p)
FROM boats, building_types bt
WHERE boats.building_id = b.id AND bt.id = b.type_id AND bt.key = 'feuerwache';

INSERT INTO equipment (user_id, building_id, type_id, vehicle_id, bought_in)
SELECT v.user_id, v.building_id, e.id, v.id, v.bought_in
FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id
JOIN (VALUES ('mzb-gespann', 'anh-mzb'), ('srb-gespann', 'anh-srb'), ('srb-schwer', 'anh-srb-schwer'))
    AS m (vehicle, trailer) ON m.vehicle = t.key
JOIN equipment_types e ON e.key = m.trailer
ORDER BY v.id;
-- Als erstes Fahrzeug einer Wache im Bau bestellt: Der Anhänger wartet dort auf sein Zugfahrzeug.
INSERT INTO equipment (user_id, building_id, type_id, bought_in)
SELECT b.user_id, b.id, e.id, b.id
FROM constructions c JOIN buildings b ON b.id = c.building_id JOIN vehicle_types t ON t.id = c.vehicle_type_id
JOIN (VALUES ('mzb-gespann', 'anh-mzb'), ('srb-gespann', 'anh-srb'), ('srb-schwer', 'anh-srb-schwer'))
    AS m (vehicle, trailer) ON m.vehicle = t.key
JOIN equipment_types e ON e.key = m.trailer
WHERE b.user_id IS NOT NULL;
UPDATE constructions c SET vehicle_type_id = n.id
FROM vehicle_types t
JOIN (VALUES ('mzb-gespann', 'gw-wasserrettung'), ('srb-gespann', 'zf-see'), ('srb-schwer', 'zf-see'))
    AS m (vehicle, tow) ON m.vehicle = t.key
JOIN vehicle_types n ON n.key = m.tow
WHERE c.vehicle_type_id = t.id;

-- Die Zugfahrzeuge brauchen keinen Lehrgang mehr. Wer nur deshalb außer Dienst stand, ist wieder einsatzbereit.
UPDATE vehicles v SET type_id = n.id, status = CASE WHEN v.status = 6 AND NOT v.out_of_service AND v.crew > 0
    AND v.unavailable_until IS NULL AND NOT EXISTS (SELECT 1 FROM buildings b WHERE b.id = v.building_id AND b.volunteer)
    AND n.required_trainings_json = '[]' THEN 2 ELSE v.status END
FROM vehicle_types t
JOIN (VALUES ('mzb-gespann', 'gw-wasserrettung'), ('srb-gespann', 'zf-see'), ('srb-schwer', 'zf-see'))
    AS m (vehicle, tow) ON m.vehicle = t.key
JOIN vehicle_types n ON n.key = m.tow
WHERE v.type_id = t.id;

UPDATE vehicle_types SET active = false WHERE key IN ('mzb-gespann', 'srb-gespann', 'srb-schwer');
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json - 'feuerwache' WHERE key = 'mzb-gespann';
UPDATE building_types SET extensions_json = (
    SELECT jsonb_agg(CASE WHEN e.item ? 'unlocks' THEN jsonb_set(e.item, '{unlocks}', (e.item -> 'unlocks') - 'mzb-gespann')
                          ELSE e.item END ORDER BY e.n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e (item, n))
WHERE jsonb_path_exists(extensions_json, '$[*].unlocks[*] ? (@ == "mzb-gespann")');

-- Alarmvorlagen suchen jetzt nach der Funktion des Bootes, nicht mehr nach dem Gespann.
UPDATE aao_presets SET requirements_json = (
    SELECT jsonb_agg(jsonb_build_object('kind', kind, 'key', key, 'count', least(count, 50)) ORDER BY n)
    FROM (SELECT CASE WHEN m.role IS NULL THEN i.item ->> 'kind' ELSE 'role' END AS kind,
                 coalesce(m.role, i.item ->> 'key') AS key, sum((i.item ->> 'count')::int) AS count, min(i.n) AS n
          FROM jsonb_array_elements(requirements_json) WITH ORDINALITY AS i (item, n)
          LEFT JOIN (VALUES ('mzb-gespann', 'MZB'), ('srb-gespann', 'SRB'), ('srb-schwer', 'SRBS')) AS m (vehicle, role)
              ON m.vehicle = i.item ->> 'key' AND i.item ->> 'kind' = 'type'
          GROUP BY 1, 2) merged)
WHERE jsonb_path_exists(requirements_json,
    '$[*] ? (@.kind == "type" && (@.key == "mzb-gespann" || @.key == "srb-gespann" || @.key == "srb-schwer"))');

-- Der Lkw der THW-Fachgruppe ist kein Anhänger, sein Kurzname klang nur so.
UPDATE vehicle_types SET name = 'Lkw mit Netzersatzanlage', short_name = 'Lkw NEA 50'
WHERE key = 'nea-50' AND name = 'Fahrzeug mit Netzersatzanlage' AND short_name = 'NEA 50';

-- Anhänger, die noch ohne Zugfahrzeug auf der Wache stehen, bekommen das erste passende.
DO $$
DECLARE
    trailer record;
BEGIN
    FOR trailer IN SELECT e.id, e.building_id, t.carriers_json FROM equipment e JOIN equipment_types t ON t.id = e.type_id
                   WHERE t.kind = 'TRAILER' AND e.vehicle_id IS NULL ORDER BY e.id LOOP
        UPDATE equipment SET vehicle_id = (
            SELECT v.id FROM vehicles v JOIN vehicle_types vt ON vt.id = v.type_id
            WHERE v.building_id = trailer.building_id AND v.status IN (2, 6) AND trailer.carriers_json ? vt.key
                AND NOT EXISTS (SELECT 1 FROM equipment o JOIN equipment_types ot ON ot.id = o.type_id
                                WHERE o.vehicle_id = v.id AND ot.kind = 'TRAILER')
            ORDER BY v.id LIMIT 1)
        WHERE id = trailer.id;
    END LOOP;
END $$;

-- Das MZF nimmt dieselben Rollcontainer mit wie das MTF-L. Eine selbst eingetragene Ladefläche bleibt.
UPDATE vehicle_types SET capabilities_json = '{"load": 15}'::jsonb || capabilities_json WHERE key = 'mzf';
UPDATE equipment_types SET carriers_json = carriers_json || '["mzf"]'
WHERE kind = 'MODULE' AND carriers_json ? 'mtf-l' AND NOT carriers_json ? 'mzf';
