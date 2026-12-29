-- Den GW-Bt gibt es auch auf Feuerwachen mit der Erweiterung „Verpflegungsdienst“, dort mit eigenem Stellplatz.
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["feuerwache"]'
WHERE key = 'gw-betreuung' AND NOT jsonb_exists(allowed_building_types_json, 'feuerwache');
UPDATE vehicle_types SET capabilities_json = capabilities_json || '{"category": "Betreuungszug"}'
WHERE key = 'gw-betreuung' AND capabilities_json ->> 'category' = 'Ortsverband';
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"mtw-verpflegung"', '"mtw-verpflegung", "gw-betreuung"')::jsonb
WHERE key = 'feuerwache' AND extensions_json::text NOT LIKE '%"gw-betreuung"%';

-- Das Motorrettungsboot kommt aus den Startdaten. Es wird wie die anderen Boote freigeschaltet und steht auf denselben Stellplätzen.
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"anh-rtb-2"', '"anh-rtb-2", "anh-mrb"')::jsonb
WHERE key = 'feuerwache' AND extensions_json::text NOT LIKE '%"anh-mrb"%';
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"anh-mzb"', '"anh-mzb", "anh-mrb"')::jsonb
WHERE key = 'seg-standort' AND extensions_json::text NOT LIKE '%"anh-mrb"%';
