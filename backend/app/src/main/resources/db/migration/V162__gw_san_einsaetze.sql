-- Einsätze für den GW-San entstehen auch ohne Ortsverband. Hat das Team Freischaltung oder Bedarf geändert, bleibt das jeweilige Feld, wie es ist.
UPDATE mission_templates SET unlock_json = '{"anyBuildings": ["seg-standort", "feuerwache"], "vehicles": 3}'
WHERE key = 'seg-volkslauf' AND unlock_json = '{"buildings": {"seg-standort": 1}, "vehicles": 3}';
UPDATE mission_templates SET unlock_json = '{"buildings": {"rettungswache": 1}, "anyBuildings": ["seg-standort", "feuerwache"], "vehicles": 6}'
WHERE key = 'rd64-kantine-welle' AND unlock_json = '{"buildings": {"rettungswache": 1, "seg-standort": 1}, "vehicles": 6}';
UPDATE mission_templates SET unlock_json = '{"anyBuildings": ["seg-standort", "feuerwache"], "vehicles": 3}'
WHERE key = 'rd65-dienst-konzert' AND unlock_json = '{"buildings": {"seg-standort": 1}, "vehicles": 3}';
UPDATE mission_templates SET requirements_json = '[{"type": "vehicle", "role": "KTW", "count": 2}, {"type": "vehicle", "role": "GWSAN", "count": 1}]'
WHERE key = 'rd65-dienst-konzert' AND requirements_json = '[{"type": "vehicle", "role": "KTWB", "count": 2}, {"type": "vehicle", "role": "GWSAN", "count": 1}]';
UPDATE mission_templates SET unlock_json = '{"anyBuildings": ["seg-standort", "feuerwache"], "vehicles": 2}'
WHERE key = 'rd65-dienst-volksfest' AND unlock_json = '{"buildings": {"seg-standort": 1}, "vehicles": 2}';
UPDATE mission_templates SET requirements_json = '[{"type": "vehicle", "role": "KTW", "count": 1}, {"type": "vehicle", "role": "GWSAN", "count": 1}]'
WHERE key = 'rd65-dienst-volksfest' AND requirements_json = '[{"type": "vehicle", "role": "KTWB", "count": 1}, {"type": "vehicle", "role": "GWSAN", "count": 1}]';
UPDATE mission_templates SET patients_json = jsonb_set(patients_json, '{role}', '"KTW"')
WHERE key = 'seg-volkslauf' AND patients_json ->> 'role' = 'KTWB';
