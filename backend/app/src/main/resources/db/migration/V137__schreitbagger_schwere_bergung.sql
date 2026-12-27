-- Der Schreitbagger gehört zur Fachgruppe Schwere Bergung. Wer die Erweiterung schon hat, behält sie samt Bagger, der Schlüssel bleibt gleich.
-- Was das Team im Adminbereich selbst geändert hat, bleibt.
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE
        WHEN x ->> 'key' = 'schreitbagger' THEN x
            || CASE WHEN x ->> 'name' = 'Fachgruppe Räumen: Schreitbagger' THEN '{"name": "Fachgruppe Schwere Bergung: Schreitbagger"}'::jsonb ELSE '{}' END
            || CASE WHEN x -> 'requires' = '["fachgruppe-raeumen"]' AND EXISTS (
                    -- Eine Voraussetzung muss in der Liste weiter oben stehen.
                    SELECT 1 FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS o(y, m) WHERE y ->> 'key' = 'fachgruppe-schwere-bergung' AND m < n)
                THEN '{"requires": ["fachgruppe-schwere-bergung"]}'::jsonb ELSE '{}' END
        ELSE x END ORDER BY n) FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e(x, n))
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "schreitbagger"}]';

UPDATE equipment_types SET
    capabilities_json = CASE WHEN capabilities_json ->> 'category' = 'Fachgruppe Räumen'
        THEN capabilities_json || '{"category": "Fachgruppe Schwere Bergung"}'
            || CASE WHEN capabilities_json -> 'order' = '5010' THEN '{"order": 9010}'::jsonb ELSE '{}' END ELSE capabilities_json END,
    carriers_json = CASE WHEN carriers_json = '["mlw-5", "gkw", "lkw-k9"]' THEN '["mzgw-sb", "gkw", "mlw-5", "lkw-k9"]'::jsonb ELSE carriers_json END
WHERE key = 'thw-anh-schreitbagger';

-- Einen Kipper hat nur die Fachgruppe Räumen, die braucht man für den Schreitbagger nicht mehr.
UPDATE mission_templates SET requirements_json = (SELECT jsonb_agg(CASE WHEN x ->> 'role' = 'KIPPER' THEN jsonb_set(x, '{role}', '"MZGW"') ELSE x END ORDER BY n)
    FROM jsonb_array_elements(requirements_json) WITH ORDINALITY AS e(x, n))
WHERE key = 'thw-schreit-ufer' AND requirements_json = '[{"role": "SCHREIT", "type": "vehicle", "count": 1}, {"role": "KIPPER", "type": "vehicle", "count": 1}]';
