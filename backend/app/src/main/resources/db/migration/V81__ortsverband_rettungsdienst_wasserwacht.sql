-- Erweiterung „Wasserwacht“ für den Ortsverband Rettungsdienst. Neue Fahrzeuge und Boote kommen aus den Startdaten.
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "wasserwacht", "name": "Wasserwacht", "cost": 200000, "minutes": 480, "unlocks": ["gw-wasserrettung", "gw-tauchen", "mtf-stroemung", "anh-mzb"], "countsAs": "wasserrettungswache"}]'::jsonb
WHERE key = 'seg-standort' AND NOT extensions_json @> '[{"key": "wasserwacht"}]';
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["seg-standort"]'
WHERE key IN ('gw-wasserrettung', 'gw-tauchen', 'mtf-stroemung') AND NOT allowed_building_types_json ? 'seg-standort';
UPDATE equipment_types t SET
    allowed_building_types_json = CASE WHEN allowed_building_types_json ? 'seg-standort' THEN allowed_building_types_json
        ELSE allowed_building_types_json || '["seg-standort"]' END,
    carriers_json = carriers_json || (SELECT coalesce(jsonb_agg(k ORDER BY n), '[]')
        FROM jsonb_array_elements('["gw-tus", "gw-san", "mzf-seg"]'::jsonb) WITH ORDINALITY AS c(k, n) WHERE NOT t.carriers_json @> jsonb_build_array(k))
WHERE key = 'anh-mzb';
