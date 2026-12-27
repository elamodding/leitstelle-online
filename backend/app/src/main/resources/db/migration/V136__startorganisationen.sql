-- Mit Wasserrettung, Bergrettung und Seenotrettung kann man anfangen. Dafür braucht jede ein erstes Fahrzeug.
UPDATE vehicle_types SET capabilities_json = capabilities_json || '{"starter": true}'
WHERE key IN ('gw-wasserrettung', 'bergrettungsfahrzeug', 'kuestenfahrzeug');

-- Auch bei Gebäuden, die das Team schon bearbeitet hat, denn dort lässt der Abgleich beim Start alles, wie es ist.
UPDATE building_types SET properties_json = '{"firstStation": true}' || properties_json
WHERE key IN ('bundespolizeirevier', 'wasserrettungswache', 'bergrettungswache', 'seenotrettungsstation', 'kaserne', 'zollamt',
    'raeumdienst-stuetzpunkt', 'betriebshof');
UPDATE building_types SET properties_json = '{"firstCost": 130000}' || properties_json WHERE key = 'kaserne' AND base_cost = 150000;
UPDATE building_types SET properties_json = '{"startEquipment": ["anh-srb"]}' || properties_json WHERE key = 'seenotrettungsstation';
