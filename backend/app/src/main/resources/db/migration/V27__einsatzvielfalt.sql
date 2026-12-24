-- Der Anfahrtsweg jeder Einsatzkraft ist jetzt auf der Karte zu sehen, dafür braucht jede Wache mehr als acht Wege.
-- Sie entstehen beim nächsten Alarm neu.
UPDATE buildings SET homes_json = NULL WHERE homes_json IS NOT NULL;

-- Ein THW-Ortsverband ist ehrenamtlich besetzt. Wer das nicht möchte, stellt ihn in den Details auf Hauptamt um.
UPDATE building_types SET properties_json = properties_json || '{"volunteerOption": true}'
WHERE key = 'thw-ortsverband' AND NOT properties_json ? 'volunteerOption';
UPDATE buildings SET volunteer = true WHERE alliance_id IS NULL AND NOT volunteer
    AND type_id IN (SELECT id FROM building_types WHERE key = 'thw-ortsverband');
INSERT INTO jobs (type, ref_id, run_at, unique_key)
SELECT 'station.duty', b.id, now(), 'station.duty:' || b.id FROM buildings b JOIN building_types t ON t.id = b.type_id
WHERE b.volunteer AND t.key = 'thw-ortsverband'
ON CONFLICT (unique_key) DO NOTHING;

-- Neue Erweiterung der Feuerwache. Der SeedLoader ändert die Erweiterungen vorhandener Gebäude nicht.
UPDATE building_types SET extensions_json = extensions_json || $ext$[{"key": "analytische-task-force", "name": "Analytische Task Force", "cost": 250000, "minutes": 720, "unlocks": ["elw-atf", "gw-atf"], "bays": [{"count": 2, "types": ["elw-atf", "gw-atf"]}]}]$ext$::jsonb
WHERE key = 'feuerwache' AND NOT jsonb_path_exists(extensions_json, '$[*] ? (@.key == "analytische-task-force")');

-- Kleine Hilfeleistungen schafft auch das neue Kleinalarmfahrzeug. Löschfahrzeuge können das weiterhin.
UPDATE vehicle_types SET capabilities_json = jsonb_set(capabilities_json, '{roles}', capabilities_json -> 'roles' || '["KLEIN"]')
WHERE capabilities_json -> 'roles' ? 'LF' AND NOT capabilities_json -> 'roles' ? 'KLEIN';
UPDATE mission_templates SET requirements_json = '[{"type": "vehicle", "role": "KLEIN", "count": 1}]'
WHERE key = 'h1-tuer' AND requirements_json = '[{"type": "vehicle", "role": "LF", "count": 1}]';

-- Ein Krankenhaus kann eine eigene Rettungswache bekommen.
UPDATE building_types SET extensions_json = extensions_json || $ext$[{"key": "rettungswache", "name": "Rettungswache mit 3 Stellplätzen", "cost": 60000, "minutes": 120, "slots": 3, "personnel": 20, "staff": 4, "unlocks": ["rtw", "nef", "ktw", "grtw", "naw", "itw", "kdow-lna", "kdow-orgl"], "countsAs": "rettungswache"}, {"key": "rettungswache-ausbau", "name": "Rettungswache: 3 weitere Stellplätze", "cost": 45000, "minutes": 180, "slots": 3, "personnel": 12, "requires": ["rettungswache"]}]$ext$::jsonb
WHERE key = 'krankenhaus' AND NOT jsonb_path_exists(extensions_json, '$[*] ? (@.key starts with "rettungswache")');
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["krankenhaus"]'
WHERE key IN ('rtw', 'nef', 'ktw', 'grtw', 'naw', 'itw', 'kdow-lna', 'kdow-orgl')
    AND NOT allowed_building_types_json ? 'krankenhaus';
