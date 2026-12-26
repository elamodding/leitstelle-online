-- Den MTW OV kauft man ohne Erweiterung. Wer sie schon hat oder gerade baut, behält ihre zwei Stellplätze als allgemeine.
WITH done AS (
    DELETE FROM constructions WHERE kind = 'EXTENSION' AND key = 'ov-mannschaftstransport' RETURNING id, building_id
), job AS (
    DELETE FROM jobs j USING done WHERE j.type = 'building.construction' AND j.ref_id = done.id
)
UPDATE buildings b SET bonus_slots = b.bonus_slots + 2, extensions_json = b.extensions_json - 'ov-mannschaftstransport'
WHERE jsonb_exists(b.extensions_json, 'ov-mannschaftstransport') OR b.id IN (SELECT building_id FROM done);

UPDATE building_types SET extensions_json = (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e (x, n) WHERE x ->> 'key' <> 'ov-mannschaftstransport')
WHERE extensions_json @> '[{"key": "ov-mannschaftstransport"}]';

-- Eigene Einsatzvorlagen, die danach fragen, kämen sonst nie wieder.
UPDATE mission_templates SET unlock_json = CASE WHEN unlock_json -> 'extensions' = '["ov-mannschaftstransport"]' THEN unlock_json - 'extensions'
    ELSE jsonb_set(unlock_json, '{extensions}', (unlock_json -> 'extensions') - 'ov-mannschaftstransport') END
WHERE unlock_json -> 'extensions' @> '["ov-mannschaftstransport"]';
