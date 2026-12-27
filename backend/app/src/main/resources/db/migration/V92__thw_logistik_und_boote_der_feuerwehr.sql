-- Neue Erweiterungen des THW-Ortsverbands. Fahrzeuge, Anhänger und Ausbildungen dazu kommen aus den Startdaten.
UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(x ORDER BY n), '[]')
    FROM jsonb_array_elements('[
        {"key": "schreitbagger", "name": "Fachgruppe Räumen: Schreitbagger", "cost": 80000, "minutes": 480, "requires": ["fachgruppe-raeumen"], "unlocks": ["thw-anh-schreitbagger"], "bays": [{"count": 1, "types": ["thw-anh-schreitbagger"]}]},
        {"key": "geruestsystem", "name": "Einsatz-Gerüstsystem (EGS)", "cost": 25000, "minutes": 300, "requires": ["tz1-notversorgung"], "unlocks": ["thw-anh-egs"], "bays": [{"count": 1, "types": ["thw-anh-egs"]}]},
        {"key": "fachgruppe-materialwirtschaft", "name": "Fachgruppe Logistik-Materialwirtschaft", "cost": 75000, "minutes": 720, "unlocks": ["lkw-9-lkr-mw", "thw-anh-12-mw", "mtw-mw", "thw-anh-2-mw"], "bays": [{"count": 1, "types": ["lkw-9-lkr-mw"]}, {"count": 1, "types": ["thw-anh-12-mw"]}, {"count": 1, "types": ["mtw-mw"]}, {"count": 1, "types": ["thw-anh-2-mw"]}]},
        {"key": "trupp-verbrauchsgueter", "name": "Trupp Logistik-Verbrauchsgüterversorgung", "cost": 60000, "minutes": 480, "unlocks": ["mlw-4-logvg", "thw-anh-tandem", "stapler-logvg"], "bays": [{"count": 1, "types": ["mlw-4-logvg"]}, {"count": 1, "types": ["thw-anh-tandem"]}, {"count": 1, "types": ["stapler-logvg"]}]}
    ]'::jsonb) WITH ORDINALITY AS e(x, n) WHERE NOT t.extensions_json @> jsonb_build_array(jsonb_build_object('key', x -> 'key')))
WHERE key = 'thw-ortsverband';

-- Die Rettungsboote gibt es auch auf Feuerwachen mit der Erweiterung „Wasserrettung“.
UPDATE equipment_types t SET
    allowed_building_types_json = CASE WHEN allowed_building_types_json ? 'feuerwache' THEN allowed_building_types_json
        ELSE allowed_building_types_json || '["feuerwache"]' END,
    carriers_json = t.carriers_json || (SELECT coalesce(jsonb_agg(k ORDER BY n), '[]')
        FROM jsonb_array_elements('["gw-taucher", "gw-hochwasser", "gw-l1", "gw-l2-wasser", "gw-nachschub", "lkw-fw", "gw-l2", "mtf-l", "lf-l", "sw-1000", "sw-2000", "sw-kats", "sw-2000-tr", "hlf-20", "hlf-10", "rw", "hlf-16", "rw-1", "rw-2", "mtf", "mzf", "tsf-w", "lf-20", "tsf", "mlf", "lf-8-6", "lf-10", "lf-16-12", "lf-16-ts", "lf-20-kats", "lf-24", "tlf-2000", "tlf-3000", "tlf-4000", "tlf-16-25", "tlf-24-50", "lf-8", "lf-10-6", "lf-10-kats", "lf-16", "lf-20-16", "stlf-10-6", "stlf-20-25", "ulf", "tlf-8-18", "tlf-16-24", "tlf-16-45", "tlf-20-40", "tlf-20-40-sl", "tlf-24-48", "trotlf-16", "tlf-wald", "gtlf", "tlf-8-8", "tlf-16", "ptlf-4000", "tlf-3000-w", "tlf-5000-w", "gtlf-10000-w"]'::jsonb) WITH ORDINALITY AS c(k, n) WHERE NOT t.carriers_json @> jsonb_build_array(k))
WHERE key IN ('anh-rtb-1', 'anh-rtb-2');

-- Freischaltung und Anhänger-Stellplätze. Eigene Änderungen aus dem Editor bleiben.
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE
        WHEN x ->> 'key' = 'wasserrettung' THEN jsonb_set(x, '{unlocks}', coalesce(x -> 'unlocks', '[]')
            || CASE WHEN x -> 'unlocks' ? 'anh-rtb-1' THEN '[]' ELSE '["anh-rtb-1"]'::jsonb END
            || CASE WHEN x -> 'unlocks' ? 'anh-rtb-2' THEN '[]' ELSE '["anh-rtb-2"]'::jsonb END)
        WHEN x ->> 'key' IN ('anhaenger-stellplatz-1', 'anhaenger-stellplatz-2') AND NOT coalesce(x #> '{bays,0,types}', '[]') ? 'anh-th'
            AND x #> '{bays,0,types}' IS NOT NULL
            THEN jsonb_set(x, '{bays,0,types}', (x #> '{bays,0,types}') || '["anh-th", "anh-rtb-1", "anh-rtb-2"]')
        ELSE x END ORDER BY n) FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e(x, n))
WHERE key = 'feuerwache' AND jsonb_array_length(extensions_json) > 0;

-- Der neue Rüstwagen 3 zieht dieselben Anhänger wie der Rüstwagen 2.
UPDATE equipment_types SET carriers_json = carriers_json || '["rw-3"]' WHERE carriers_json ? 'rw-2' AND NOT carriers_json ? 'rw-3';

-- Den MTW TZ gibt es nur noch mit einem Zugtrupp. Vorhandene Fahrzeuge bleiben.
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE
        WHEN x ->> 'key' IN ('tz1-zugtrupp', 'tz2-zugtrupp') AND NOT coalesce(x -> 'unlocks', '[]') ? 'mtw-tz'
            THEN jsonb_set(x, '{unlocks}', coalesce(x -> 'unlocks', '[]') || '["mtw-tz"]')
        ELSE x END ORDER BY n) FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e(x, n))
WHERE key = 'thw-ortsverband' AND jsonb_array_length(extensions_json) > 0;
UPDATE mission_templates SET unlock_json = unlock_json || '{"extensions": ["tz1-zugtrupp", "tz2-zugtrupp"]}'
WHERE key IN ('thw-gebaeudeeinsturz', 'thw-deichsicherung', 'h3-hausecke-thw') AND NOT unlock_json ? 'extensions';
