-- Aus dem SEG-Standort des Katastrophenschutzes wird der Ortsverband des Rettungsdienstes. Der Schlüssel bleibt, damit
-- vorhandene Gebäude, Fahrzeuge und Vorlagen weiter zueinander passen.
UPDATE building_types SET org = 'ems',
    name = CASE WHEN name = 'SEG-Standort' THEN 'Ortsverband Rettungsdienst' ELSE name END,
    properties_json = properties_json || '{"volunteerOption": true, "minBuildings": 1}'
WHERE key = 'seg-standort';
UPDATE buildings SET volunteer = true WHERE alliance_id IS NULL AND NOT volunteer
    AND type_id IN (SELECT id FROM building_types WHERE key = 'seg-standort');
INSERT INTO jobs (type, ref_id, run_at, unique_key)
SELECT 'station.duty', b.id, now(), 'station.duty:' || b.id FROM buildings b JOIN building_types t ON t.id = b.type_id
WHERE b.volunteer AND t.key = 'seg-standort'
ON CONFLICT (unique_key) DO NOTHING;

-- Rettungswachen können ehrenamtlich besetzt werden. Hauptamtliche kosten dort wie bisher kein Gehalt.
UPDATE building_types SET properties_json = properties_json || '{"volunteerOption": true, "freeStaff": true}'
WHERE key = 'rettungswache' AND NOT properties_json ? 'volunteerOption';

UPDATE vehicle_types SET org = 'ems', capabilities_json = jsonb_build_object('category', 'Ortsverband', 'order', CASE key
    WHEN 'gw-san' THEN 5101 WHEN 'ktw-b' THEN 5102 ELSE 5103 END) || capabilities_json
WHERE key IN ('gw-san', 'ktw-b', 'gw-betreuung');
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["seg-standort"]'
WHERE key IN ('rtw', 'ktw') AND NOT allowed_building_types_json ? 'seg-standort';

-- Die Kräfte dieser Einsätze gehören jetzt zum Rettungsdienst, auch in schon laufenden.
UPDATE missions m SET org = 'ems', requirements_json = replace(m.requirements_json::text, '"org": "thw"', '"org": "ems"')::jsonb
FROM mission_templates t WHERE t.id = m.template_id AND t.key LIKE 'seg-%' AND m.org = 'thw';
UPDATE mission_templates SET org = 'ems',
    requirements_json = replace(requirements_json::text, '"org": "thw"', '"org": "ems"')::jsonb,
    reinforcements_json = replace(reinforcements_json::text, '"org": "thw"', '"org": "ems"')::jsonb
WHERE key LIKE 'seg-%' AND org = 'thw';
