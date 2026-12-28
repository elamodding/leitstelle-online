-- Anhänger Ölsperre, Transport und Jugendfeuerwehr stehen überall dort, wo auch der Logistikanhänger Wassergefahren steht.
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"anh-wassergefahren"', '"anh-wassergefahren", "anh-oelsperre", "anh-transport", "anh-jugend"')::jsonb
WHERE key = 'feuerwache' AND NOT extensions_json::text LIKE '%"anh-oelsperre"%';

-- Einsätze mit Ölsperre entstehen auch bei Wachen mit Stellplatz für Anhänger. Hat das Team die Freischaltung geändert, bleibt sie, wie sie ist.
UPDATE mission_templates SET unlock_json = jsonb_set(unlock_json::jsonb, '{extensions}', '["abroll-stellplatz-1", "abroll-stellplatz-2", "anhaenger-stellplatz-1", "anhaenger-stellplatz-2", "gebaeudekomplex"]')
WHERE key IN ('fw92-oelsperre-fluss', 'fw92-oelsperre-hafen', 'fw92-oelsperre-teich') AND unlock_json::jsonb -> 'extensions' = '["abroll-stellplatz-1", "abroll-stellplatz-2", "gebaeudekomplex"]';

-- Zwei Einsätze waren an eine Jahreszeit gebunden und kamen dadurch nur, wenn ein Event sie nannte.
UPDATE mission_templates SET season = NULL WHERE key = 'fw96-ktlf-weinberg' AND season = 'Sommer';
UPDATE mission_templates SET season = NULL, weather_json = '["SNOW"]' WHERE key = 'fw92-saege-schneebruch' AND season = 'Winter';
