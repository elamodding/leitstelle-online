-- Hubschrauber landen mit Patienten nur noch an Krankenhäusern mit Landeplatz. Neue Installationen haben ihn aus den Startdaten.
UPDATE building_types SET extensions_json = '[{"key": "hubschrauberlandeplatz", "name": "Hubschrauberlandeplatz", "cost": 60000, "minutes": 240, "helipad": true}]'::jsonb || extensions_json
WHERE key = 'krankenhaus' AND NOT extensions_json @> '[{"key": "hubschrauberlandeplatz"}]';
-- Hat das Team schon selbst eine Erweiterung dieses Namens angelegt, bleibt sie und zählt ab jetzt als Landeplatz.
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE WHEN e.x ->> 'key' = 'hubschrauberlandeplatz' THEN e.x || '{"helipad": true}' ELSE e.x END ORDER BY e.n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'krankenhaus';
-- Das Bundeswehrkrankenhaus und selbst angelegte Gebäude mit Betten bleiben für Hubschrauber erreichbar.
UPDATE building_types SET properties_json = properties_json || '{"helipad": true}'
WHERE key <> 'krankenhaus' AND (jsonb_path_exists(properties_json, '$.beds ? (@ > 0)') OR jsonb_path_exists(extensions_json, '$[*].beds ? (@ > 0)'));

-- Alle Krankenhäuser, die es schon gibt, bekommen den Landeplatz geschenkt, auch angefangene und die der Verbünde.
UPDATE buildings SET extensions_json = extensions_json || '["hubschrauberlandeplatz"]'
WHERE type_id = (SELECT id FROM building_types WHERE key = 'krankenhaus') AND NOT jsonb_exists(extensions_json, 'hubschrauberlandeplatz');

-- Reisetempo der Hubschrauber wie bei den echten Mustern. Was das Team selbst geändert hat, bleibt.
UPDATE vehicle_types v SET capabilities_json = jsonb_set(v.capabilities_json, '{speedKmh}', to_jsonb(n.fast))
FROM (VALUES
    ('rth', 220, 240),
    ('rth-winde', 230, 240),
    ('phub', 210, 240),
    ('sar-rth', 230, 240),
    ('bw-mth', 250, 280),
    ('bw-sth', 250, 275),
    ('bw-marine', 240, 275),
    ('bpol-heli', 220, 255),
    ('bpol-heli-transport', 250, 270)) n(key, slow, fast)
WHERE v.key = n.key AND v.capabilities_json ->> 'speedKmh' = n.slow::text;
