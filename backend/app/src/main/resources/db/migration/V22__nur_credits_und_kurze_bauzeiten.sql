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
