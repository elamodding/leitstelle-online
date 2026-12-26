-- Leitstelle als Erweiterung der Feuerwache, für alle, die kein eigenes Leitstellengebäude bauen wollen.
-- Neue Installationen haben sie aus den Startdaten.
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "ils", "name": "Integrierte Leitstelle (ILS)", "cost": 200000, "minutes": 180, "controlCenter": true}]'::jsonb
WHERE key = 'feuerwache' AND NOT extensions_json @> '[{"key": "ils"}]';
