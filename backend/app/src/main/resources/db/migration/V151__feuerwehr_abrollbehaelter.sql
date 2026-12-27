-- Neue Abrollbehälter, die Anhänger mit Kippmulde und Motorkettensägen und das Unfallhilfsfahrzeug bekommen in der Feuerwache Freischaltung und Stellplatz.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE
        WHEN x ->> 'key' = 'bahnrettung' THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["uhf", "ab-strab"]', 'bays', coalesce(x -> 'bays', '[]') || '[{"count": 1, "types": ["uhf"]}]')
        WHEN x ->> 'key' = 'gebaeudekomplex' THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["ab-pumpen", "ab-universal", "ab-oelwehr", "ab-oelsperre", "ab-schaummittel", "ab-kats", "ab-wasserrettung", "ab-belueftung", "ab-bau", "ab-deichschutz", "ab-zelt", "ab-notunterkunft", "ab-atem-strahlenschutz", "ab-hochvolt"]'::jsonb)
        WHEN x ->> 'key' IN ('abroll-stellplatz-1', 'abroll-stellplatz-2') THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["ab-pumpen", "ab-universal", "ab-oelwehr", "ab-oelsperre", "ab-schaummittel", "ab-kats", "ab-wasserrettung", "ab-belueftung", "ab-bau", "ab-deichschutz", "ab-zelt", "ab-notunterkunft", "ab-atem-strahlenschutz", "ab-hochvolt"]'::jsonb,
            'bays', (SELECT coalesce(jsonb_agg(CASE WHEN bay -> 'types' @> '["ab-ruest"]' THEN bay || jsonb_build_object('types', (bay -> 'types') || '["ab-strab", "ab-pumpen", "ab-universal", "ab-oelwehr", "ab-oelsperre", "ab-schaummittel", "ab-kats", "ab-wasserrettung", "ab-belueftung", "ab-bau", "ab-deichschutz", "ab-zelt", "ab-notunterkunft", "ab-atem-strahlenschutz", "ab-hochvolt"]'::jsonb) ELSE bay END ORDER BY i), '[]')
                FROM jsonb_array_elements(coalesce(x -> 'bays', '[]')) WITH ORDINALITY y(bay, i)))
        WHEN x ->> 'key' IN ('anhaenger-stellplatz-1', 'anhaenger-stellplatz-2') THEN x || jsonb_build_object(
            'bays', (SELECT coalesce(jsonb_agg(CASE WHEN bay -> 'types' @> '["anh-schlauch"]' THEN bay || jsonb_build_object('types', (bay -> 'types') || '["anh-kippmulde", "anh-mks"]') ELSE bay END ORDER BY i), '[]')
                FROM jsonb_array_elements(coalesce(x -> 'bays', '[]')) WITH ORDINALITY y(bay, i)))
        ELSE x END ORDER BY n) FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'feuerwache' AND jsonb_array_length(extensions_json) > 0 AND NOT extensions_json::text LIKE '%"ab-pumpen"%';

-- Ölsperren gibt es jetzt auch als Abrollbehälter.
UPDATE vehicle_roles SET label = 'Einheit mit Ölsperren', label_plural = 'Einheiten mit Ölsperren' WHERE key = 'OELSPERRE' AND label = 'Ölsperren auf Anhänger';
