-- Mehr Platz für Anhänger und Abrollbehälter: weitere Stufen in Feuerwache und FTZ. Sie übernehmen Typen, Preis und Bauzeit
-- der letzten vorhandenen Stufe, damit Änderungen des Teams auch hier gelten. Neue Installationen haben sie aus den Startdaten.
UPDATE building_types b SET extensions_json = (
    SELECT jsonb_agg(CASE WHEN b.key = 'ftz' AND x ->> 'key' = 'abroll-stellplatz' AND n.step IS NULL AND NOT jsonb_exists(x, 'series')
                              THEN x || '{"series": "Abrollbehälter-Stellplätze"}'
                          WHEN n.step IS NULL THEN x
                          ELSE x || jsonb_build_object(
                              'key', n.base || '-' || n.step, 'name', n.label || ' ' || n.step,
                              'series', coalesce(x ->> 'series', 'Abrollbehälter-Stellplätze'),
                              'cost', (x ->> 'cost')::bigint * n.places, 'minutes', least(greatest(720, (x ->> 'minutes')::int), (x ->> 'minutes')::int * n.places),
                              'requires', jsonb_build_array(CASE WHEN n.step = n.first THEN x ->> 'key' ELSE n.base || '-' || (n.step - 1) END),
                              'bays', (SELECT coalesce(jsonb_agg(y || jsonb_build_object('count', (y ->> 'count')::int * n.places) ORDER BY k), '[]')
                                       FROM jsonb_array_elements(coalesce(x -> 'bays', '[]')) WITH ORDINALITY AS bay (y, k))) END
                     ORDER BY e.i, n.step NULLS FIRST)
    FROM jsonb_array_elements(b.extensions_json) WITH ORDINALITY AS e (x, i)
    CROSS JOIN LATERAL (
        SELECT NULL::text AS base, NULL::text AS label, NULL::int AS step, NULL::int AS first, NULL::int AS places
        UNION ALL
        SELECT v.base, v.label, s, v.first, v.places
        FROM (VALUES ('feuerwache', 'anhaenger-stellplatz-2', 'anhaenger-stellplatz', 'Anhänger-Stellplätze', 3, 6, 2),
                     ('feuerwache', 'abroll-stellplatz-2', 'abroll-stellplatz', 'Abrollbehälter-Stellplatz', 3, 6, 1),
                     ('ftz', 'abroll-stellplatz', 'abroll-stellplatz', 'Abrollbehälter-Stellplätze', 2, 3, 1)
             ) v (building, source, base, label, first, last, places), generate_series(v.first, v.last) s
        WHERE v.building = b.key AND v.source = x ->> 'key'
          -- Eine gleichnamige Erweiterung des Teams bleibt.
          AND NOT b.extensions_json @> jsonb_build_array(jsonb_build_object('key', v.base || '-' || s))
    ) n)
WHERE b.key IN ('feuerwache', 'ftz') AND jsonb_array_length(b.extensions_json) > 0;
