-- Diese Abrollbehälter hatten in keinem Stellplatz einen Platz und ließen sich deshalb nicht kaufen.
-- Der SeedLoader ändert die Erweiterungen vorhandener Gebäude nicht.
WITH added(key) AS (VALUES ('ab-mess'), ('ab-telestapler'), ('ab-dekon-zivil'), ('ab-wfs'), ('ab-manv'))
UPDATE building_types SET extensions_json = (
    SELECT jsonb_agg(CASE WHEN e.value ->> 'key' IN ('abroll-stellplatz-1', 'abroll-stellplatz-2') THEN
        e.value || jsonb_build_object(
            'unlocks', coalesce(e.value -> 'unlocks', '[]') || (SELECT coalesce(jsonb_agg(a.key), '[]') FROM added a
                WHERE NOT coalesce(e.value -> 'unlocks', '[]') ? a.key),
            'bays', (SELECT coalesce(jsonb_agg(CASE WHEN b.value -> 'types' ? 'ab-ruest' THEN
                b.value || jsonb_build_object('types', b.value -> 'types' || (SELECT coalesce(jsonb_agg(a.key), '[]') FROM added a
                    WHERE NOT b.value -> 'types' ? a.key))
                ELSE b.value END ORDER BY b.ordinality), '[]')
                FROM jsonb_array_elements(coalesce(e.value -> 'bays', '[]')) WITH ORDINALITY b))
        ELSE e.value END ORDER BY e.ordinality)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY e)
WHERE key = 'feuerwache' AND jsonb_array_length(extensions_json) > 0;
