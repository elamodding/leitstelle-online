-- Der Schwerlast-RTW steht in Feuerwache und Krankenhaus wie der gewöhnliche RTW nur mit der passenden Erweiterung.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE WHEN coalesce(x -> 'unlocks', '[]') @> '["rtw"]' AND NOT x -> 'unlocks' @> '["rtw-schwerlast"]'
        THEN jsonb_set(x, '{unlocks}', x -> 'unlocks' || '["rtw-schwerlast"]') ELSE x END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY AS e(x, n))
WHERE t.key IN ('feuerwache', 'krankenhaus') AND t.extensions_json @> '[{"unlocks": ["rtw"]}]';
