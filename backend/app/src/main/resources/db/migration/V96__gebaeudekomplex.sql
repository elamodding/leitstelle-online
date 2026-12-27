-- Der Wechsellader braucht nur einen freien Stellplatz. Eigene Plätze für ihn und die Behälter bleiben, wie sie sind.
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(
        CASE WHEN x -> 'unlocks' @> '["wlf"]' THEN jsonb_set(x, '{unlocks}', (x -> 'unlocks') - 'wlf') ELSE x END ORDER BY n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e (x, n))
WHERE extensions_json @> '[{"unlocks": ["wlf"]}]';

-- Gebäudekomplex: 15 Stellplätze auch für Anhänger und Abrollbehälter. Neue Installationen haben ihn aus den Startdaten.
UPDATE building_types SET extensions_json = jsonb_build_array('{"key": "gebaeudekomplex", "name": "Gebäudekomplex", "cost": 500000, "minutes": 720, "slots": 15, "flexible": true}'::jsonb
    || CASE WHEN key = 'feuerwache' THEN jsonb_build_object('unlocks', (SELECT coalesce(jsonb_agg(DISTINCT u), '[]')
        -- Was das Team dort geändert hat, gilt auch für den Gebäudekomplex.
        FROM jsonb_array_elements(extensions_json) x, jsonb_array_elements(x -> 'unlocks') u WHERE x ->> 'key' LIKE 'abroll-stellplatz-%')) ELSE '{}'::jsonb END) || extensions_json
WHERE key IN ('feuerwache', 'rettungswache', 'notarztstandort', 'polizeirevier', 'bereitschaftspolizei', 'thw-ortsverband', 'seg-standort', 'wasserrettungswache', 'bergrettungswache', 'seenotrettungsstation')
  AND NOT extensions_json @> '[{"key": "gebaeudekomplex"}]';
