-- Bagger und Stapler fahren nicht mehr selbst, ein Lkw bringt sie auf dem Tieflader. „Kettenbagger auf Tieflader“ kommt aus den Startdaten.
-- Vorhandene Fahrzeuge verlädt der Server, sobald sie auf ihrer Wache stehen, siehe LowLoaders.
UPDATE equipment_types SET active = true, name = 'Schreitbagger auf Tieflader', short_name = 'Anh Schreitbagger',
    cost = coalesce((SELECT cost FROM vehicle_types WHERE key = 'thw-schreitbagger'), cost),
    carriers_json = '["mlw-5", "mzgw-sb", "gkw", "lkw-k9"]',
    capabilities_json = capabilities_json || '{"roles": ["SCHREIT"], "carries": "thw-schreitbagger", "category": "Fachgruppe Schwere Bergung", "order": 9010}'
WHERE key = 'thw-anh-schreitbagger';

-- Beide teilen sich den Platz des bisherigen Fahrzeugs und passen auf die Anhänger-Stellplätze.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE
        WHEN x ->> 'key' LIKE 'thw-anhaenger-stellplatz-%' THEN replace(x::text, '"thw-anh-schlb"', '"thw-anh-schlb", "thw-anh-schreitbagger", "thw-anh-kettenbagger"')::jsonb
        ELSE replace(replace(x::text, '"thw-schreitbagger"', '"thw-schreitbagger", "thw-anh-schreitbagger"'),
            '"thw-kettenbagger"', '"thw-kettenbagger", "thw-anh-kettenbagger"')::jsonb END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'thw-ortsverband' AND jsonb_array_length(extensions_json) > 0 AND extensions_json::text NOT LIKE '%"thw-anh-kettenbagger"%';

-- Laufende Baupläne kaufen gleich den Anhänger.
UPDATE blueprints SET content_json = replace(replace(replace(content_json::text, '"thw-schreitbagger"', '"thw-anh-schreitbagger"'),
    '"thw-kettenbagger"', '"thw-anh-kettenbagger"'), '"stapler-logvg"', '"thw-anh-stapler"')::jsonb
WHERE content_json::text ~ '"(thw-schreitbagger|thw-kettenbagger|stapler-logvg)"';
UPDATE planned_sites SET wish_json = replace(replace(replace(wish_json::text, '"thw-schreitbagger"', '"thw-anh-schreitbagger"'),
    '"thw-kettenbagger"', '"thw-anh-kettenbagger"'), '"stapler-logvg"', '"thw-anh-stapler"')::jsonb
WHERE wish_json::text ~ '"(thw-schreitbagger|thw-kettenbagger|stapler-logvg)"';

-- Alarmvorlagen suchen nach der Funktion statt nach dem Fahrzeug, sie steckt jetzt im Zugfahrzeug.
UPDATE aao_presets SET requirements_json = replace(replace(replace(requirements_json::text,
    '"key": "thw-schreitbagger", "kind": "type"', '"key": "SCHREIT", "kind": "role"'),
    '"key": "thw-kettenbagger", "kind": "type"', '"key": "KETTENBAGGER", "kind": "role"'),
    '"key": "stapler-logvg", "kind": "type"', '"key": "STAPLER", "kind": "role"')::jsonb
WHERE requirements_json::text ~ '"(thw-schreitbagger|thw-kettenbagger|stapler-logvg)"';
