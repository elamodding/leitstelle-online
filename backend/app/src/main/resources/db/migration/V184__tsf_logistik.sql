-- Das TSF-L kommt aus den Startdaten. Es zieht dieselben Anhänger wie das TSF-W und lädt dieselben Rollcontainer wie das LF-L.
UPDATE equipment_types SET carriers_json = carriers_json || '["tsf-l"]'
WHERE key IN ('anh-schlauch', 'anh-mzb', 'anh-rtb-1', 'anh-rtb-2', 'anh-mrb', 'anh-sonderloeschmittel', 'anh-tierrettung', 'rc-oel',
        'rc-hoehenrettung', 'rc-unwetter', 'rc-schlauch-klein', 'rc-drohne', 'rc-sonderloeschmittel-klein', 'rc-sonderloeschmittel-gross', 'rc-tierrettung', 'rc-waldbrand',
        'anh-e-sauger', 'anh-lima', 'anh-th', 'anh-kippmulde', 'anh-mks', 'anh-wassergefahren', 'anh-oelsperre', 'anh-transport',
        'anh-jugend', 'rc-licht', 'rc-tragkraftspritze')
    AND NOT jsonb_exists(carriers_json, 'tsf-l');

-- Auf den Stellplätzen der Erweiterungen Tierrettung und Waldbrand steht es wie das LF-L.
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"lf-l"', '"lf-l", "tsf-l"')::jsonb
WHERE key = 'feuerwache' AND extensions_json::text NOT LIKE '%"tsf-l"%';
