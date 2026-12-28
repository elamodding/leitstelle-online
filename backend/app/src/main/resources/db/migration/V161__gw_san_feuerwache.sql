-- Der GW-San steht auch auf Feuerwachen mit der Erweiterung „Rettungsdienst“. Im Kaufmenü findet man ihn beim Rettungsdienst.
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["feuerwache"]'
WHERE key = 'gw-san' AND NOT jsonb_exists(allowed_building_types_json, 'feuerwache');
UPDATE vehicle_types SET capabilities_json = capabilities_json || '{"category": "Rettungsdienst"}'
WHERE key = 'gw-san' AND capabilities_json ->> 'category' = 'Ortsverband';

UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE WHEN x ->> 'key' = 'rettungsdienst' AND NOT coalesce(x -> 'unlocks', '[]') @> '["gw-san"]'
        THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["gw-san"]') ELSE x END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'feuerwache' AND extensions_json @> '[{"key": "rettungsdienst"}]';

-- Was die Fahrzeuge einer Feuerwache brauchen, lehrt auch die Feuerwehrschule.
UPDATE trainings SET also_at_json = also_at_json || '["feuerwehrschule"]'
WHERE key = 'sanitaetseinsatz' AND school <> 'feuerwehrschule' AND NOT jsonb_exists(also_at_json, 'feuerwehrschule');
