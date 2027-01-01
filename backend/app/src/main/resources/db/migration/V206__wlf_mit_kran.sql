-- WLF-K, AB-Kranzubehör, Lehrgang und Einsätze kommen aus den Startdaten. Das WLF-K nimmt alles mit, was auch das WLF mitnimmt.
UPDATE equipment_types SET carriers_json = carriers_json || '["wlf-k"]' WHERE jsonb_exists(carriers_json, 'wlf') AND NOT jsonb_exists(carriers_json, 'wlf-k');

-- Es steht auf denselben Stellplätzen wie das WLF, der neue Behälter neben den anderen.
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"wlf"', '"wlf", "wlf-k"')::jsonb
WHERE extensions_json::text LIKE '%"wlf"%' AND extensions_json::text NOT LIKE '%"wlf-k"%';
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"ab-kommunikation"', '"ab-kommunikation", "ab-kranzubehoer"')::jsonb
WHERE key = 'feuerwache' AND extensions_json::text NOT LIKE '%"ab-kranzubehoer"%';
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"ab-loesch"', '"ab-loesch", "ab-kranzubehoer"')::jsonb
WHERE key = 'ftz' AND extensions_json::text NOT LIKE '%"ab-kranzubehoer"%';

-- Der Feuerwehrkran kann alles, was ein Ladekran kann.
UPDATE vehicle_types SET capabilities_json = jsonb_set(capabilities_json, '{roles}', capabilities_json -> 'roles' || '["FWLADEKRAN"]')
WHERE key = 'fwk' AND capabilities_json -> 'roles' @> '["KRAN"]' AND NOT capabilities_json -> 'roles' @> '["FWLADEKRAN"]';

-- Für leichtere Lasten genügt jetzt ein Ladekran.
UPDATE mission_templates SET requirements_json = replace(requirements_json::text, '"KRAN"', '"FWLADEKRAN"')::jsonb
WHERE key IN ('h2-baum-wohnhaus', 'fw64-auto-rollt-weiher', 'fw64-kuh-schwimmbecken');

-- Hat ein Land eine eigene Kennung für das WLF, gilt sie auch für das WLF-K.
UPDATE callsign_schemes SET codes_json = codes_json || jsonb_build_object('wlf-k', CASE codes_json ->> 'wlf' WHEN 'WLF' THEN 'WLF-K' ELSE codes_json ->> 'wlf' END)
WHERE jsonb_exists(codes_json, 'wlf') AND NOT jsonb_exists(codes_json, 'wlf-k');
