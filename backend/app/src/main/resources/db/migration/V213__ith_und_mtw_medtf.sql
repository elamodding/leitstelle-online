-- ITH, ITH mit Winde, MTW der Medizinischen Task Force, ihre Einsätze und die neuen Funktionen kommen aus den Startdaten.

-- Der ITH mit Winde kommt mit derselben Erweiterung wie der RTH mit Winde und steht auf demselben Stellplatz. Der MTW bekommt einen eigenen.
-- Fehlt im Adminbereich die Erweiterung, kommt nichts dazu. Hat das Team den Typ schon selbst eingetragen, bleibt alles, wie es ist.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE WHEN w.type IS NULL OR x::text LIKE '%"' || w.type || '"%' THEN x
        ELSE x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || jsonb_build_array(w.type), 'bays', CASE
            WHEN w.beside IS NULL THEN coalesce(x -> 'bays', '[]') || jsonb_build_array(jsonb_build_object('count', 1, 'types', jsonb_build_array(w.type)))
            ELSE replace(coalesce(x -> 'bays', '[]')::text, '"' || w.beside || '"', '"' || w.beside || '", "' || w.type || '"')::jsonb END) END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n)
    LEFT JOIN (VALUES ('luftrettungsstation', 'windenrettung', 'ith-winde', 'rth-winde'), ('seg-standort', 'medizinische-task-force', 'mtf-mtw', NULL))
        w(building, extension, type, beside) ON w.building = t.key AND w.extension = x ->> 'key')
WHERE key IN ('luftrettungsstation', 'seg-standort') AND jsonb_array_length(extensions_json) > 0;

-- Hat ein Land eigene Kennungen für RTH und MTW des Sanitätsdienstes, gelten sie auch für die neuen Typen.
UPDATE callsign_schemes SET codes_json = (SELECT jsonb_object_agg(n.key, codes_json -> n.old) FROM (VALUES ('ith', 'rth'), ('ith-winde', 'rth-winde'), ('mtf-mtw', 'mtw-seg')) n(key, old)
        WHERE jsonb_exists(codes_json, n.old)) || codes_json
WHERE codes_json ?| ARRAY ['rth', 'rth-winde', 'mtw-seg'];
