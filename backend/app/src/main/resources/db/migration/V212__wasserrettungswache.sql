-- MTW, KdoW und ELW der Wasserrettung, das Luftkissenboot, seine Einsätze und die neuen Funktionen kommen aus den Startdaten.

-- Der MTW zieht die Boote wie der Gerätewagen.
UPDATE equipment_types SET carriers_json = carriers_json || '["mtw-wasser"]'
WHERE key IN ('anh-mzb', 'anh-mrb', 'anh-rtb-1', 'anh-rtb-2') AND NOT jsonb_exists(carriers_json, 'mtw-wasser');

-- Die beiden Rettungstransportboote gibt es auch auf der Wasserrettungswache. Im Kaufmenü stehen sie bei den anderen Booten, außer das Team hat sie schon umsortiert.
UPDATE equipment_types SET allowed_building_types_json = allowed_building_types_json || '["wasserrettungswache"]'
WHERE key IN ('anh-rtb-1', 'anh-rtb-2') AND NOT jsonb_exists(allowed_building_types_json, 'wasserrettungswache');
UPDATE equipment_types SET capabilities_json = capabilities_json || jsonb_build_object('category', 'Wasserrettung', 'order', CASE key WHEN 'anh-rtb-1' THEN 6005 ELSE 6006 END)
WHERE key IN ('anh-rtb-1', 'anh-rtb-2') AND capabilities_json ->> 'category' = 'Ortsverband' AND capabilities_json ->> 'order' = CASE key WHEN 'anh-rtb-1' THEN '5110' ELSE '5111' END;

-- Einsätze im ganz flachen Wasser verlangen ein Schlauchboot.
UPDATE equipment_types SET capabilities_json = jsonb_set(capabilities_json, '{roles}', coalesce(capabilities_json -> 'roles', '[]') || '["SCHLAUCHB"]')
WHERE key IN ('anh-rtb-1', 'thw-anh-schlb') AND NOT coalesce(capabilities_json -> 'roles', '[]') @> '["SCHLAUCHB"]';

-- Das Luftkissenboot wird wie das Motorrettungsboot freigeschaltet und steht auf denselben Stellplätzen.
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"anh-mrb"', '"anh-mrb", "anh-luftkissenboot"')::jsonb
WHERE key IN ('feuerwache', 'seg-standort') AND extensions_json::text NOT LIKE '%"anh-luftkissenboot"%';
-- Fehlt im Adminbereich der Nachbareintrag, kommt die Freischaltung trotzdem dazu. Sonst wäre es ohne Ausbau zu kaufen.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE WHEN w.extension IS NOT NULL AND NOT coalesce(x -> 'unlocks', '[]') @> '["anh-luftkissenboot"]'
        THEN x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || '["anh-luftkissenboot"]') ELSE x END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY e(x, n)
    LEFT JOIN (VALUES ('feuerwache', 'wasserrettung'), ('seg-standort', 'wasserwacht')) w(building, extension) ON w.building = t.key AND w.extension = x ->> 'key')
WHERE key IN ('feuerwache', 'seg-standort') AND jsonb_array_length(extensions_json) > 0;

-- Hat ein Land eigene Kennungen für KdoW, ELW und MTW des Sanitätsdienstes, gelten sie auch für die der Wasserrettung.
UPDATE callsign_schemes SET codes_json = (SELECT jsonb_object_agg(n.key, codes_json -> n.old) FROM (VALUES ('kdow-wasser', 'kdow-seg'), ('elw-wasser', 'elw-seg'), ('mtw-wasser', 'mtw-seg')) n(key, old)
        WHERE jsonb_exists(codes_json, n.old)) || codes_json
WHERE codes_json ?| ARRAY ['kdow-seg', 'elw-seg', 'mtw-seg'];
