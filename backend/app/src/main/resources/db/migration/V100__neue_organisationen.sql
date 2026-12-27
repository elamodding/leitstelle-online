-- Neue Erweiterungen für vorhandene Gebäude. Neue Gebäude, Fahrzeuge und Lehrgänge kommen aus den Startdaten.
UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "krisenintervention", "name": "Notfallseelsorge und Krisenintervention", "cost": 30000, "minutes": 90, "unlocks": ["psnv-wagen", "psnv-bus"], "bays": [{"count": 1, "types": ["psnv-wagen"]}, {"count": 1, "types": ["psnv-bus"]}]},
        {"key": "kinderrettung", "name": "Kinderrettung", "cost": 70000, "minutes": 180, "unlocks": ["kinder-nef", "baby-naw"], "bays": [{"count": 1, "types": ["kinder-nef"]}, {"count": 1, "types": ["baby-naw"]}]}
    ]'::jsonb) WITH ORDINALITY AS a(x, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = x ->> 'key'))
WHERE t.key = 'rettungswache';

UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "kinderrettung", "name": "Kinderrettung", "cost": 70000, "minutes": 180, "unlocks": ["kinder-nef", "baby-naw"], "bays": [{"count": 1, "types": ["kinder-nef"]}, {"count": 1, "types": ["baby-naw"]}], "requires": ["rettungswache"]}
    ]'::jsonb) WITH ORDINALITY AS a(x, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = x ->> 'key'))
WHERE t.key = 'krankenhaus';

UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "windenrettung", "name": "Windenrettung", "cost": 90000, "minutes": 240, "unlocks": ["rth-winde"], "bays": [{"count": 1, "types": ["rth-winde"]}]}
    ]'::jsonb) WITH ORDINALITY AS a(x, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = x ->> 'key'))
WHERE t.key = 'luftrettungsstation';

UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "krisenintervention", "name": "Notfallseelsorge und Krisenintervention", "cost": 30000, "minutes": 90, "unlocks": ["psnv-wagen", "psnv-bus"], "bays": [{"count": 1, "types": ["psnv-wagen"]}, {"count": 1, "types": ["psnv-bus"]}]},
        {"key": "betreuungszug", "name": "Betreuungszug", "cost": 80000, "minutes": 180, "unlocks": ["btz-fuehrung", "btz-lkw", "btz-kueche", "btz-mtw"], "bays": [{"count": 1, "types": ["btz-fuehrung"]}, {"count": 1, "types": ["btz-lkw"]}, {"count": 1, "types": ["btz-kueche"]}, {"count": 2, "types": ["btz-mtw"]}]},
        {"key": "medizinische-task-force", "name": "Medizinische Task Force", "cost": 180000, "minutes": 360, "unlocks": ["mtf-fuehrung", "mtf-behandlung", "mtf-dekon", "mtf-ktw"], "bays": [{"count": 1, "types": ["mtf-fuehrung"]}, {"count": 2, "types": ["mtf-behandlung"]}, {"count": 1, "types": ["mtf-dekon"]}, {"count": 4, "types": ["mtf-ktw"]}]}
    ]'::jsonb) WITH ORDINALITY AS a(x, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = x ->> 'key'))
WHERE t.key = 'seg-standort';

UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "krisenintervention", "name": "Notfallseelsorge und Krisenintervention", "cost": 30000, "minutes": 90, "unlocks": ["psnv-wagen", "psnv-bus"], "bays": [{"count": 1, "types": ["psnv-wagen"]}, {"count": 1, "types": ["psnv-bus"]}]},
        {"key": "loeschrobotik", "name": "Löschroboter", "cost": 120000, "minutes": 300, "unlocks": ["gw-loeschroboter"], "bays": [{"count": 1, "types": ["gw-loeschroboter"]}]},
        {"key": "tunnelrettung", "name": "Tunnelrettung", "cost": 160000, "minutes": 360, "unlocks": ["tlf-tunnel", "rtf-tunnel"], "bays": [{"count": 1, "types": ["tlf-tunnel"]}, {"count": 1, "types": ["rtf-tunnel"]}]},
        {"key": "pressestelle", "name": "Pressestelle", "cost": 30000, "minutes": 90, "unlocks": ["kdow-presse"], "bays": [{"count": 1, "types": ["kdow-presse"]}]},
        {"key": "sonderloeschmittel", "name": "Pulver und Kohlendioxid", "cost": 50000, "minutes": 120, "unlocks": ["tlf-pulver"], "bays": [{"count": 1, "types": ["tlf-pulver"]}]},
        {"key": "notfallmanager", "name": "Notfallmanager der Bahn", "cost": 20000, "minutes": 60, "unlocks": ["nfm-bahn"], "bays": [{"count": 1, "types": ["nfm-bahn"]}], "requires": ["bahnrettung"]}
    ]'::jsonb) WITH ORDINALITY AS a(x, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = x ->> 'key'))
WHERE t.key = 'feuerwache';

UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "hoehlenrettung", "name": "Höhlenrettung", "cost": 80000, "minutes": 180, "unlocks": ["gw-hoehle"], "bays": [{"count": 1, "types": ["gw-hoehle"]}]},
        {"key": "drohnenrettung", "name": "Drohnen für die Suche", "cost": 45000, "minutes": 90, "unlocks": ["drohne-berg"], "bays": [{"count": 1, "types": ["drohne-berg"]}]}
    ]'::jsonb) WITH ORDINALITY AS a(x, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = x ->> 'key'))
WHERE t.key = 'bergrettungswache';

UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "drohnenrettung", "name": "Drohnen für die Suche", "cost": 45000, "minutes": 90, "unlocks": ["drohne-see"], "bays": [{"count": 1, "types": ["drohne-see"]}]}
    ]'::jsonb) WITH ORDINALITY AS a(x, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = x ->> 'key'))
WHERE t.key = 'seenotrettungsstation';

UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "gueterverkehr", "name": "Güterverkehrskontrolle", "cost": 60000, "minutes": 120, "unlocks": ["balm-kontrolle", "balm-waage"], "bays": [{"count": 1, "types": ["balm-kontrolle"]}, {"count": 1, "types": ["balm-waage"]}]},
        {"key": "pressestelle", "name": "Pressestelle", "cost": 30000, "minutes": 90, "unlocks": ["fustw-presse"], "bays": [{"count": 1, "types": ["fustw-presse"]}]}
    ]'::jsonb) WITH ORDINALITY AS a(x, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = x ->> 'key'))
WHERE t.key = 'polizeirevier';

-- Lehrgänge, die auch die neuen Schulen anbieten
UPDATE trainings SET also_at_json = also_at_json || '["bundeswehr-ausbildungszentrum"]' WHERE key = 'notarzt' AND school <> 'bundeswehr-ausbildungszentrum' AND NOT jsonb_exists(also_at_json, 'bundeswehr-ausbildungszentrum');
UPDATE trainings SET also_at_json = also_at_json || '["bundeswehr-ausbildungszentrum"]' WHERE key = 'notfallsanitaeter' AND school <> 'bundeswehr-ausbildungszentrum' AND NOT jsonb_exists(also_at_json, 'bundeswehr-ausbildungszentrum');
UPDATE trainings SET also_at_json = also_at_json || '["bundeswehr-ausbildungszentrum"]' WHERE key = 'agt' AND school <> 'bundeswehr-ausbildungszentrum' AND NOT jsonb_exists(also_at_json, 'bundeswehr-ausbildungszentrum');
UPDATE trainings SET also_at_json = also_at_json || '["bundeswehr-ausbildungszentrum"]' WHERE key = 'drohne' AND school <> 'bundeswehr-ausbildungszentrum' AND NOT jsonb_exists(also_at_json, 'bundeswehr-ausbildungszentrum');
UPDATE trainings SET also_at_json = also_at_json || '["bergrettungsschule"]' WHERE key = 'drohne' AND school <> 'bergrettungsschule' AND NOT jsonb_exists(also_at_json, 'bergrettungsschule');
UPDATE trainings SET also_at_json = also_at_json || '["seenotrettungsschule"]' WHERE key = 'drohne' AND school <> 'seenotrettungsschule' AND NOT jsonb_exists(also_at_json, 'seenotrettungsschule');
UPDATE trainings SET also_at_json = also_at_json || '["bundespolizeiakademie"]' WHERE key = 'drohne' AND school <> 'bundespolizeiakademie' AND NOT jsonb_exists(also_at_json, 'bundespolizeiakademie');
UPDATE trainings SET also_at_json = also_at_json || '["bundeswehr-ausbildungszentrum"]' WHERE key = 'verpflegungshelfer' AND school <> 'bundeswehr-ausbildungszentrum' AND NOT jsonb_exists(also_at_json, 'bundeswehr-ausbildungszentrum');
UPDATE trainings SET also_at_json = also_at_json || '["bundespolizeiakademie"]' WHERE key = 'diensthund' AND school <> 'bundespolizeiakademie' AND NOT jsonb_exists(also_at_json, 'bundespolizeiakademie');
UPDATE trainings SET also_at_json = also_at_json || '["zollschule"]' WHERE key = 'diensthund' AND school <> 'zollschule' AND NOT jsonb_exists(also_at_json, 'zollschule');
UPDATE trainings SET also_at_json = also_at_json || '["kampfmittelschule"]' WHERE key = 'bergungstaucher' AND school <> 'kampfmittelschule' AND NOT jsonb_exists(also_at_json, 'kampfmittelschule');

-- Pulver und Kohlendioxid zählen in Kilogramm, getrennt vom Schaummittel
UPDATE vehicle_types SET capabilities_json = '{"powder": 750}'::jsonb || capabilities_json WHERE key = 'trotlf-16';
UPDATE vehicle_types SET capabilities_json = '{"powder": 500}'::jsonb || capabilities_json WHERE key = 'flf';
UPDATE vehicle_types SET capabilities_json = '{"powder": 250, "co2": 120}'::jsonb || capabilities_json WHERE key = 'ulf';
UPDATE vehicle_types SET capabilities_json = '{"powder": 250}'::jsonb || capabilities_json WHERE key = 'gtlf';
UPDATE equipment_types SET capabilities_json = '{"powder": 250, "co2": 60}'::jsonb || capabilities_json WHERE key = 'anh-sonderloeschmittel';
UPDATE equipment_types SET capabilities_json = '{"powder": 1500, "co2": 360}'::jsonb || capabilities_json WHERE key = 'ab-sonderloeschmittel';
UPDATE equipment_types SET capabilities_json = '{"powder": 100, "co2": 30}'::jsonb || capabilities_json WHERE key = 'rc-sonderloeschmittel-klein';
UPDATE equipment_types SET capabilities_json = '{"powder": 250, "co2": 60}'::jsonb || capabilities_json WHERE key = 'rc-sonderloeschmittel-gross';
