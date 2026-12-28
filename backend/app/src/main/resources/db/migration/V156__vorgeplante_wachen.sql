-- Eine vorgeplante Wache kann eine ganze Fahrzeugliste mitbringen, aus der beim Bauen der Bauplan wird.
ALTER TABLE planned_sites ADD COLUMN wish_json jsonb;

-- Wer ein Ticket auf Discord übernommen hat, ohne dass sein Spielkonto zum Team gehört.
ALTER TABLE discord_game_tickets ADD COLUMN claimed_by text;

-- Der Logistikanhänger Wassergefahren steht auf den Stellplätzen für Anhänger.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE
        WHEN x ->> 'key' IN ('anhaenger-stellplatz-1', 'anhaenger-stellplatz-2') THEN x || jsonb_build_object(
            'bays', (SELECT coalesce(jsonb_agg(CASE WHEN bay -> 'types' @> '["anh-schlauch"]' THEN bay || jsonb_build_object('types', (bay -> 'types') || '["anh-wassergefahren"]') ELSE bay END ORDER BY i), '[]')
                FROM jsonb_array_elements(coalesce(x -> 'bays', '[]')) WITH ORDINALITY y(bay, i)))
        ELSE x END ORDER BY n) FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'feuerwache' AND jsonb_array_length(extensions_json) > 0 AND NOT extensions_json::text LIKE '%"anh-wassergefahren"%';
