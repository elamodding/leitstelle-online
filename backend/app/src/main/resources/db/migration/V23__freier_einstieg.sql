-- Neue Spieler dürfen auch mit dem THW anfangen. Eigene Werte des Teams bleiben.
UPDATE building_types SET properties_json = jsonb_set(properties_json, '{minBuildings}', '0')
WHERE key = 'thw-ortsverband' AND properties_json -> 'minBuildings' = '3';

-- Fachbereiche, mit denen der erste Ortsverband beginnen kann. Der SeedLoader lässt bearbeitete Gebäude aus.
-- Hat das Team eine Erweiterung gelöscht, entfällt der Fachbereich dazu.
UPDATE building_types SET properties_json = properties_json || jsonb_build_object('startAreas', (
    SELECT jsonb_agg(area ORDER BY position) FROM jsonb_array_elements($areas$[
    {"key": "bergung", "name": "Bergungsgruppe", "text": "Der Allrounder: abstützen, heben, sägen und Wege freimachen.", "vehicles": ["gkw"]},
    {"key": "notversorgung", "name": "Fachgruppe Notversorgung", "text": "Licht, Strom und Notinstandsetzung nach Schäden.", "extension": "tz1-notversorgung", "vehicles": ["mzgw"]},
    {"key": "raeumen", "name": "Fachgruppe Räumen", "text": "Trümmer, Geröll und umgestürzte Hindernisse beseitigen.", "extension": "fachgruppe-raeumen", "vehicles": ["mlw-5"]},
    {"key": "wasserschaden", "name": "Fachgruppe Wasserschaden/Pumpen", "text": "Große Wassermengen abpumpen und Überflutungen bekämpfen.", "extension": "fachgruppe-wasserschaden", "vehicles": ["mzgw-pumpe", "mlw-4", "lkw-7-lbw-wp"]},
    {"key": "elektro", "name": "Fachgruppe Elektroversorgung", "text": "Gebäude und Einsatzstellen mit Notstrom versorgen.", "extension": "fachgruppe-elektroversorgung", "vehicles": ["lkw-7-lbw-e"]},
    {"key": "schwere-bergung", "name": "Fachgruppe Schwere Bergung", "text": "Tonnenschwere Lasten heben, ziehen und sichern.", "extension": "fachgruppe-schwere-bergung", "vehicles": ["mzgw-sb"]},
    {"key": "brueckenbau", "name": "Fachgruppe Brückenbau", "text": "Behelfsbrücken und Stege errichten.", "extension": "fachgruppe-brueckenbau", "vehicles": ["mzgw-brb"]}
]$areas$::jsonb) WITH ORDINALITY AS areas (area, position)
    WHERE NOT area ? 'extension'
       OR extensions_json @> jsonb_build_array(jsonb_build_object('key', area -> 'extension'))))
WHERE key = 'thw-ortsverband' AND NOT properties_json ? 'startAreas';

-- Erste Fahrzeuge, die es beim Bau einer Wache gibt.
UPDATE vehicle_types SET capabilities_json = capabilities_json || '{"starter": true}'
WHERE key IN ('rtw', 'fustw', 'gkw', 'mzgw', 'mlw-5', 'mzgw-pumpe', 'mlw-4', 'lkw-7-lbw-wp', 'lkw-7-lbw-e', 'mzgw-sb', 'mzgw-brb');
