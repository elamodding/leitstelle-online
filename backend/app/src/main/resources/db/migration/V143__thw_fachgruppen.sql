-- Der Schreitbagger ist ein eigenes Fahrzeug statt eines Anhängers. Wer ihn schon hat, behält ihn als Fahrzeug an derselben Wache, samt gezahltem Preis für den Verkauf.
-- Datenbanken ohne den alten Anhänger bekommen alles aus den Startdaten.
INSERT INTO vehicle_types (key, name, short_name, org, min_crew, max_crew, radio_code, speed_factor, cost, allowed_building_types_json, required_trainings_json, capabilities_json, icon)
SELECT 'thw-schreitbagger', 'Schreitbagger', 'SB', 'thw', 1, 2, '38/71, 39/71', 0.7, cost, '["thw-ortsverband"]', required_trainings_json,
    '{"roles": ["SCHREIT"], "category": "Fachgruppe Schwere Bergung", "order": 9010, "topSpeed": 80}', 'crane'
FROM equipment_types WHERE key = 'thw-anh-schreitbagger' ON CONFLICT (key) DO NOTHING;

CREATE TEMP TABLE moved ON COMMIT DROP AS SELECT e.id AS old, nextval(pg_get_serial_sequence('vehicles', 'id')) AS id, e.user_id, e.building_id, e.bought_in
    FROM equipment e JOIN equipment_types t ON t.id = e.type_id WHERE t.key = 'thw-anh-schreitbagger';

-- Den Funkrufnamen vergibt der Server beim Start, siehe VehicleService.
INSERT INTO vehicles (id, user_id, building_id, type_id, callsign, crew, geom, bought_in)
SELECT m.id, m.user_id, m.building_id, (SELECT id FROM vehicle_types WHERE key = 'thw-schreitbagger'), '', 0, b.geom, m.bought_in FROM moved m JOIN buildings b ON b.id = m.building_id;

UPDATE transactions t SET ref_type = 'vehicle', ref_id = m.id FROM moved m WHERE t.ref_type = 'equipment' AND t.ref_id = m.old AND t.user_id = m.user_id;
DELETE FROM container_errands WHERE equipment_id IN (SELECT old FROM moved);
DELETE FROM dropped_containers WHERE equipment_id IN (SELECT old FROM moved);
DELETE FROM equipment WHERE id IN (SELECT old FROM moved);
UPDATE equipment_types SET active = false WHERE key = 'thw-anh-schreitbagger';

UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE x ->> 'key'
        WHEN 'schreitbagger' THEN replace(x::text, '"thw-anh-schreitbagger"', '"thw-schreitbagger"')::jsonb
        WHEN 'fachgruppe-oelschaden' THEN x || jsonb_build_object(
            'unlocks', coalesce(x -> 'unlocks', '[]') || '["mlw-oel", "lkw-7-lkr-oel", "thw-anh-oelsperre", "thw-anh-mzab"]',
            'bays', coalesce(x -> 'bays', '[]') || '[{"count": 1, "types": ["mlw-oel"]}, {"count": 1, "types": ["lkw-7-lkr-oel"]}, {"count": 1, "types": ["thw-anh-oelsperre"]}, {"count": 1, "types": ["thw-anh-mzab"]}]')
        ELSE x END ORDER BY n) FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'thw-ortsverband' AND jsonb_array_length(extensions_json) > 0;

UPDATE building_types SET extensions_json = extensions_json || '[{"key": "fachgruppe-sprengen", "name": "Fachgruppe Sprengen", "cost": 150000, "minutes": 720, "unlocks": ["gw-sprengen", "mtw-sprengen", "thw-anh-dle"], "bays": [{"count": 1, "types": ["gw-sprengen"]}, {"count": 1, "types": ["mtw-sprengen"]}, {"count": 1, "types": ["thw-anh-dle"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]}]'
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "tz1-notversorgung"}, {"key": "tz1-zugtrupp"}]' AND NOT extensions_json @> '[{"key": "fachgruppe-sprengen"}]';
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "fachgruppe-infrastruktur", "name": "Fachgruppe Infrastruktur", "cost": 100000, "minutes": 720, "unlocks": ["mlw-infrastruktur", "mtw-infrastruktur"], "bays": [{"count": 1, "types": ["mlw-infrastruktur"]}, {"count": 1, "types": ["mtw-infrastruktur"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]}]'
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "tz1-notversorgung"}, {"key": "tz1-zugtrupp"}]' AND NOT extensions_json @> '[{"key": "fachgruppe-infrastruktur"}]';

UPDATE equipment_types SET carriers_json = carriers_json || '["lkw-7-lkr-oel"]' WHERE key = 'thw-anh-mzab' AND NOT carriers_json @> '["lkw-7-lkr-oel"]';
UPDATE equipment_types SET carriers_json = carriers_json || '["gw-sprengen"]' WHERE key = 'thw-anh-dle' AND NOT carriers_json @> '["gw-sprengen"]';
