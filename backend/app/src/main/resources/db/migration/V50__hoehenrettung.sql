-- Eigene Stellplätze für die Höhenrettung. Der SeedLoader ändert die Erweiterungen vorhandener Gebäude nicht.
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "hoehenrettung", "name": "Höhenrettungsgruppe", "cost": 125000, "minutes": 480, "bays": [{"count": 2, "types": ["gw-hoehenrettung", "gw-l1", "gw-l2", "mtf-l"]}]}]'::jsonb
WHERE key = 'feuerwache' AND jsonb_array_length(extensions_json) > 0
  AND NOT extensions_json @> '[{"key": "hoehenrettung"}]';
