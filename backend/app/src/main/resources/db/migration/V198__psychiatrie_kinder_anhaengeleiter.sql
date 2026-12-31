-- Patienten haben ein Alter, auch Kinder werden behandelt. Bei älteren Einträgen bleibt es unbekannt.
ALTER TABLE mission_persons ADD COLUMN age int;
ALTER TABLE clinic_cases ADD COLUMN age int;

-- Psychiatrie, Kinderstation und Kinder- und Jugendpsychiatrie für vorhandene Installationen. Neue haben alles aus den Startdaten.
UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(n ORDER BY o), '[]') FROM jsonb_array_elements('[{"key": "psychiatrie", "name": "Fachabteilung Psychiatrie", "cost": 70000, "beds": 4, "departments": ["Psychiatrie"], "bonus": 50, "minutes": 720, "clinic": {"stations": {"THERAPY": 2}}}, {"key": "psychiatrie-station", "name": "Psychiatrie: Station mit 6 Betten", "cost": 90000, "beds": 6, "minutes": 300, "requires": ["psychiatrie"], "clinic": {"stations": {"THERAPY": 1}}}, {"key": "tagesklinik", "name": "Psychiatrie: Tagesklinik", "cost": 80000, "minutes": 300, "requires": ["psychiatrie"], "clinic": {"stations": {"THERAPY": 3}, "walkIns": 25}}, {"key": "kinderstation", "name": "Kinderstation mit 8 Betten", "cost": 70000, "beds": 8, "minutes": 240, "requires": ["paediatrie"], "clinic": {"stations": {"EMERGENCY": 1}, "walkIns": 10}}, {"key": "kinderintensivstation", "name": "Kinderintensivstation mit 2 Betten", "cost": 80000, "beds": 2, "minutes": 300, "requires": ["paediatrie"], "clinic": {"stations": {"INTENSIVE": 2}}}, {"key": "kinder-jugendpsychiatrie", "name": "Fachabteilung Kinder- und Jugendpsychiatrie", "cost": 70000, "beds": 4, "departments": ["Kinder- und Jugendpsychiatrie"], "bonus": 50, "minutes": 480, "requires": ["psychiatrie", "paediatrie"], "clinic": {"stations": {"THERAPY": 1}}}]'::jsonb) WITH ORDINALITY AS a (n, o)
        WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) x WHERE x ->> 'key' = n ->> 'key')
          AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements_text(coalesce(n -> 'requires', '[]')) r
              WHERE r NOT IN ('psychiatrie') AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) x WHERE x ->> 'key' = r)))
WHERE key = 'krankenhaus' AND jsonb_array_length(extensions_json) > 0;
UPDATE building_types SET properties_json = jsonb_set(properties_json, '{departments}', properties_json -> 'departments' || '["Psychiatrie"]')
WHERE key = 'bundeswehrkrankenhaus' AND jsonb_typeof(properties_json -> 'departments') = 'array' AND NOT properties_json -> 'departments' @> '["Psychiatrie"]';
UPDATE building_types SET properties_json = jsonb_set(properties_json, '{clinic,stations,THERAPY}', '3')
WHERE key = 'bundeswehrkrankenhaus' AND jsonb_typeof(properties_json #> '{clinic,stations}') = 'object' AND properties_json #> '{clinic,stations,THERAPY}' IS NULL;

-- Die Fahrt zur Aufnahme geht jetzt in die Psychiatrie. Hat das Team den Einsatz geändert, bleibt er, wie er ist.
UPDATE mission_templates SET patients_json = jsonb_set(patients_json, '{departments}', '["Psychiatrie"]'), unlock_json = jsonb_set(unlock_json::jsonb, '{extensions}', '["psychiatrie"]')
WHERE key = 'rd64-kt-psychiatrie' AND patients_json -> 'departments' = '["Neurologie"]' AND unlock_json::jsonb = '{"buildings": {"rettungswache": 1}}';

-- Anhängeleiter, Kohlendioxid, Schaum-Wasserwerfer und Tragkraftspritze stehen überall dort, wo auch der Anhänger der Jugendfeuerwehr steht.
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"anh-jugend"', '"anh-jugend", "anh-al-18", "anh-co2", "anh-sww-500", "anh-tsa"')::jsonb
WHERE key = 'feuerwache' AND NOT extensions_json::text LIKE '%"anh-al-18"%';

-- Der Anhänger für Schläuche trägt jetzt sein übliches Kürzel. Hat das Team ihn umbenannt, bleibt sein Name.
UPDATE equipment_types SET name = 'Schlauchtransportanhänger (STA)' WHERE key = 'anh-schlauch' AND name = 'Anhänger Schlauchtransport';
UPDATE equipment_types SET short_name = 'FwA STA' WHERE key = 'anh-schlauch' AND short_name = 'Anh Schlauch';
