-- Erweiterung „Bergwacht“ für die Rettungswache. Das Schneemobil und seine Einsätze kommen aus den Startdaten.
-- Dazu gibt es das MZF des Rettungsdienstes auch auf Rettungswachen.
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "bergwacht", "name": "Bergwacht", "cost": 200000, "minutes": 480, "unlocks": ["bergrettungsfahrzeug", "gelaende-quad", "schneemobil", "berg-geraetewagen", "berg-hundefahrzeug", "gw-hoehle", "drohne-berg"], "bays": [{"count": 4, "types": ["bergrettungsfahrzeug", "gelaende-quad", "schneemobil", "berg-geraetewagen", "berg-hundefahrzeug", "gw-hoehle", "drohne-berg"]}], "countsAs": "bergrettungswache"}]'::jsonb
WHERE key = 'rettungswache' AND NOT extensions_json @> '[{"key": "bergwacht"}]';
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["rettungswache"]'
WHERE key IN ('bergrettungsfahrzeug', 'gelaende-quad', 'berg-geraetewagen', 'berg-hundefahrzeug', 'gw-hoehle', 'drohne-berg', 'mzf-seg') AND NOT allowed_building_types_json ? 'rettungswache';
-- Die Schule des Rettungsdienstes bildet alles aus, was die Fahrzeuge der Bergwacht verlangen.
UPDATE trainings SET also_at_json = also_at_json || '["rettungsschule"]'
WHERE key IN ('seil-und-winde', 'suchhund', 'hoehlenrettung', 'drohne') AND school <> 'rettungsschule' AND NOT jsonb_exists(also_at_json, 'rettungsschule');
