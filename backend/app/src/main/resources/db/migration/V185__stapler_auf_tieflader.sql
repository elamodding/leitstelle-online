-- „Geländestapler auf Tieflader“ kommt aus den Startdaten. Er teilt sich den Platz mit dem Geländestapler, der selbst fährt,
-- und passt auf die Anhänger-Stellplätze. Auf allgemeinen Stellplätzen steht er nicht.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE
        WHEN x ->> 'key' LIKE 'thw-anhaenger-stellplatz-%' THEN replace(x::text, '"thw-anh-schlb"', '"thw-anh-schlb", "thw-anh-stapler"')::jsonb
        ELSE replace(x::text, '"stapler-logvg"', '"stapler-logvg", "thw-anh-stapler"')::jsonb END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'thw-ortsverband' AND jsonb_array_length(extensions_json) > 0 AND extensions_json::text NOT LIKE '%"thw-anh-stapler"%';
