-- Anhänger-Stellplätze für den THW-Ortsverband, in Stufen wie bei der Feuerwache. Hinein passt jeder Anhänger, der dort schon auf einem festen
-- Platz steht. Wer bei seinem Zugfahrzeug steht, braucht weiter keinen. Neue Installationen haben sie aus den Startdaten.
-- Eigene Schlüssel: Unter denen der Feuerwache entstünden am Ortsverband Einsätze, die dort Anhänger der Feuerwehr verlangen.
UPDATE building_types b SET extensions_json = (
    SELECT jsonb_agg(z.x ORDER BY z.place, z.step)
    FROM (SELECT e.x, e.i AS place, 0 AS step FROM jsonb_array_elements(b.extensions_json) WITH ORDINALITY AS e (x, i)
          UNION ALL
          SELECT jsonb_build_object(
                     'key', 'thw-anhaenger-stellplatz-' || s, 'name', CASE WHEN s > 2 THEN 'Anhänger-Stellplätze ' ELSE 'Anhänger-Stellplatz ' END || s,
                     'series', 'Anhänger-Stellplätze', 'cost', CASE WHEN s > 2 THEN 150000 ELSE 75000 END, 'minutes', CASE WHEN s > 2 THEN 600 ELSE 300 END,
                     'bays', jsonb_build_array(jsonb_build_object('count', CASE WHEN s > 2 THEN 2 ELSE 1 END, 'types', t.types)))
                     || CASE WHEN s > 1 THEN jsonb_build_object('requires', jsonb_build_array('thw-anhaenger-stellplatz-' || (s - 1))) ELSE '{}' END,
                 -- Gleich hinter dem Gebäudekomplex, ohne ihn ganz oben.
                 (SELECT coalesce(max(e.i), 0) FROM jsonb_array_elements(b.extensions_json) WITH ORDINALITY AS e (x, i) WHERE e.x ->> 'key' LIKE 'gebaeudekomplex%'), s
          FROM generate_series(1, 6) s) z)
FROM (SELECT o.id, jsonb_agg(DISTINCT q.key) AS types
      FROM building_types o
      CROSS JOIN LATERAL jsonb_array_elements(o.extensions_json) x
      CROSS JOIN LATERAL jsonb_array_elements(coalesce(x -> 'bays', '[]')) y
      CROSS JOIN LATERAL jsonb_array_elements_text(coalesce(y -> 'types', '[]')) k
      JOIN equipment_types q ON q.key = k AND q.kind = 'TRAILER'
      WHERE o.key = 'thw-ortsverband'
      GROUP BY o.id) t
WHERE b.id = t.id
  -- Hat das Team dort schon eigene Stellplätze unter diesem Namen, bleibt alles beim Alten.
  AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements(b.extensions_json) y WHERE y ->> 'key' LIKE 'thw-anhaenger-stellplatz%');
