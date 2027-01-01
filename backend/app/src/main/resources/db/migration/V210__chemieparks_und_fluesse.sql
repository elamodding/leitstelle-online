-- Gebiet, in dem eine Großlage immer liegt: name, lat, lon, km.
ALTER TABLE mission_templates ADD COLUMN site_json jsonb;

-- Chemieparks und große Flüsse sind eigene Ortsarten. Vorlagen bekommen sie nur, wenn das Team die Ortsangabe nicht geändert hat.
UPDATE mission_templates m SET location_types_json = v.now::jsonb FROM (VALUES
    ('was-ausflugsschiff', '["WATER"]', '["RIVER", "WATER"]'),
    ('werk-filter', '["INDUSTRY"]', '["INDUSTRY", "CHEMPARK"]'),
    ('werk-tank', '["INDUSTRY"]', '["INDUSTRY", "CHEMPARK"]'),
    ('werk-gasleck', '["INDUSTRY"]', '["INDUSTRY", "CHEMPARK"]'),
    ('gl-tanklager', '["INDUSTRY"]', '["INDUSTRY", "CHEMPARK"]'),
    ('gl-chemiepark', '["INDUSTRY"]', '["CHEMPARK", "INDUSTRY"]'),
    ('gl-schiffsbrand', '["WATER"]', '["RIVER", "HARBOUR", "WATER"]'),
    ('gl-faehre-havarie', '["WATER"]', '["RIVER", "WATER"]'),
    ('gl-oelunfall-fluss', '["WATER"]', '["RIVER", "WATER"]'),
    ('pol64-wsp-motorschiff-alkohol', '["WATER"]', '["RIVER", "WATER"]'),
    ('pol64-wsp-grundberuehrung', '["WATER"]', '["RIVER", "WATER"]')
) AS v (key, before, now) WHERE m.key = v.key AND m.location_types_json = v.before::jsonb;
