-- Die Werkfeuerwehr wählt man beim Bau der Feuerwache, im Ausbau gibt es sie nicht mehr. Fertige und laufende Ausbauten bleiben.
-- Die Bauzeit sinkt nur, wo das Team sie nicht verändert hat: Sie gilt jetzt für die ganze Wache.
UPDATE building_types t SET extensions_json = (
    SELECT jsonb_agg(CASE WHEN e ->> 'key' = 'werkfeuerwehr'
        THEN e || '{"atBuild": true}' || CASE WHEN (e ->> 'minutes')::int = 720 THEN '{"minutes": 180}'::jsonb ELSE '{}' END ELSE e END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY x(e, n))
WHERE t.key = 'feuerwache' AND t.extensions_json @> '[{"key": "werkfeuerwehr"}]';
