-- Eine Feuerwehrschule bildet mit dieser Erweiterung auch für den Katastrophenschutz aus. Der SeedLoader ändert die Erweiterungen
-- vorhandener Gebäude nicht.
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "katastrophenschutz", "name": "Katastrophenschutz", "cost": 80000, "minutes": 60, "classrooms": 1, "teaches": "katastrophenschutzschule"}]'::jsonb
WHERE key = 'feuerwehrschule' AND NOT extensions_json @> '[{"key": "katastrophenschutz"}]'
  AND EXISTS (SELECT 1 FROM building_types k WHERE k.key = 'katastrophenschutzschule');
