-- Das THW bekommt vier Fachgruppen und Ausstattungen dazu, vorhandene Fachgruppen weitere Fahrzeuge. Neue Fahrzeuge, Rollen und Einsätze kommen aus den Startdaten.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE x ->> 'key'
        WHEN 'geruestsystem' THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["thw-anh-wb-egs"]', 'bays', coalesce(x -> 'bays', '[]') || '[{"count": 1, "types": ["thw-anh-wb-egs"]}]')
        WHEN 'fachgruppe-raeumen' THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["thw-kettenbagger", "thw-anh-tieflader"]', 'bays', coalesce(x -> 'bays', '[]') || '[{"count": 1, "types": ["thw-kettenbagger"]}, {"count": 1, "types": ["thw-anh-tieflader"]}]')
        WHEN 'fachgruppe-infrastruktur' THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["mlw-5"]', 'bays', coalesce(x -> 'bays', '[]') || '[{"count": 1, "types": ["mlw-5"]}]')
        WHEN 'fachgruppe-logistik' THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["mlw-5", "thw-anh-fkh"]', 'bays', coalesce(x -> 'bays', '[]') || '[{"count": 1, "types": ["mlw-5"]}, {"count": 1, "types": ["thw-anh-fkh"]}]')
        WHEN 'fachgruppe-materialwirtschaft' THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["mlw-5", "stapler-logvg"]', 'bays', coalesce(x -> 'bays', '[]') || '[{"count": 1, "types": ["mlw-5"]}, {"count": 1, "types": ["stapler-logvg"]}]')
        ELSE x END ORDER BY n) FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'thw-ortsverband' AND jsonb_array_length(extensions_json) > 0;

UPDATE building_types SET extensions_json = extensions_json || '[{"key": "abstuetzsystem-holz", "name": "Bergungsgruppe: Abstützsystem Holz (ASH)", "cost": 25000, "minutes": 300, "unlocks": ["thw-anh-ash"], "bays": [{"count": 1, "types": ["thw-anh-ash"]}], "requires": ["tz1-notversorgung"]}]'
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "tz1-notversorgung"}]' AND NOT extensions_json @> '[{"key": "abstuetzsystem-holz"}]';
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "fachgruppe-bergungstauchen", "name": "Fachgruppe Bergungstauchen", "cost": 200000, "minutes": 720, "unlocks": ["tauchkraftwagen", "thw-anh-rus", "thw-anh-schlb"], "bays": [{"count": 1, "types": ["tauchkraftwagen"]}, {"count": 1, "types": ["thw-anh-rus"]}, {"count": 1, "types": ["thw-anh-schlb"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]}]'
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "tz1-notversorgung"}, {"key": "tz1-zugtrupp"}]' AND NOT extensions_json @> '[{"key": "fachgruppe-bergungstauchen"}]';
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "zugtrupp-logistik", "name": "Fachzug Logistik: Zugtrupp", "cost": 40000, "minutes": 360, "unlocks": ["mtw-ztr-log"], "bays": [{"count": 1, "types": ["mtw-ztr-log"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp", "fachgruppe-logistik"]}]'
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "tz1-notversorgung"}, {"key": "tz1-zugtrupp"}, {"key": "fachgruppe-logistik"}]' AND NOT extensions_json @> '[{"key": "zugtrupp-logistik"}]';
UPDATE building_types SET extensions_json = extensions_json || '[{"key": "oertliche-gefahrenabwehr", "name": "Örtliche Gefahrenabwehr", "cost": 90000, "minutes": 720, "unlocks": ["belmog", "thw-anh-nea-300", "thw-anh-vla"], "bays": [{"count": 1, "types": ["belmog"]}, {"count": 1, "types": ["thw-anh-nea-300"]}, {"count": 1, "types": ["thw-anh-vla"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]}]'
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "tz1-notversorgung"}, {"key": "tz1-zugtrupp"}]' AND NOT extensions_json @> '[{"key": "oertliche-gefahrenabwehr"}]';

UPDATE equipment_types SET carriers_json = carriers_json || '["tauchkraftwagen"]' WHERE key = 'thw-anh-schlb' AND NOT carriers_json @> '["tauchkraftwagen"]';

UPDATE vehicle_types SET radio_code = '73/56, 79/56' WHERE key = 'tauchkraftwagen' AND radio_code = '79/56';
