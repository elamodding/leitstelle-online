-- Noch größere Wachen: Der Gebäudekomplex bekommt fünf weitere Stufen mit je 20 Plätzen und Platz für 60 Leute. Preis und Bauzeit richten sich
-- nach der vorhandenen ersten Stufe, damit Änderungen des Teams auch hier gelten. Neue Installationen haben sie aus den Startdaten.
UPDATE building_types b SET extensions_json = (
    SELECT jsonb_agg(CASE WHEN n.step IS NULL AND x ->> 'key' = 'gebaeudekomplex' THEN jsonb_build_object('series', 'Gebäudekomplex') || x
                          WHEN n.step IS NULL THEN x
                          ELSE jsonb_build_object(
                              'key', 'gebaeudekomplex-' || n.step, 'name', 'Gebäudekomplex ' || n.step, 'series', coalesce(x ->> 'series', 'Gebäudekomplex'),
                              'cost', coalesce((x ->> 'cost')::numeric, 0)::bigint * (n.step + 1) / 2, 'minutes', coalesce((x ->> 'minutes')::numeric, 720)::int,
                              'slots', 20, 'flexible', true, 'personnel', 60,
                              'requires', jsonb_build_array(CASE WHEN n.step = 2 THEN 'gebaeudekomplex' ELSE 'gebaeudekomplex-' || (n.step - 1) END)) END
                     ORDER BY e.i, n.step NULLS FIRST)
    FROM jsonb_array_elements(b.extensions_json) WITH ORDINALITY AS e (x, i)
    CROSS JOIN LATERAL (
        SELECT NULL::int AS step
        UNION ALL
        -- Hat das Team schon eine gleichnamige Erweiterung, bleibt alles beim Alten.
        SELECT s FROM generate_series(2, 6) s
        WHERE x ->> 'key' = 'gebaeudekomplex' AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements(b.extensions_json) y WHERE y ->> 'key' ~ '^gebaeudekomplex-[2-6]$')
    ) n)
WHERE b.extensions_json @> '[{"key": "gebaeudekomplex"}]';
