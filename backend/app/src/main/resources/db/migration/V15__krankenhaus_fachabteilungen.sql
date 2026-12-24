-- Fachabteilungen mit eigener Vergütung, Großkrankenhaus und Bezahlung mit Premiumwährung.
-- Gemerkt für die volle Erstattung bei einem frühen Abriss.
ALTER TABLE buildings ADD COLUMN premium_paid bigint NOT NULL DEFAULT 0;

-- Im Admin-Bereich bearbeitete Inhalte werden nicht überschrieben. Schon gebaute Erweiterungen behalten ihren Schlüssel.
UPDATE building_types t SET extensions_json = '[{"key": "intensivstation", "name": "Intensivstation mit 4 Betten", "cost": 45000, "beds": 4, "minutes": 150}, {"key": "gynaekologie", "name": "Fachabteilung Gynäkologie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Gynäkologie"], "bonus": 50, "minutes": 10080}, {"key": "urologie", "name": "Fachabteilung Urologie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Urologie"], "bonus": 50, "minutes": 10080}, {"key": "unfallchirurgie", "name": "Fachabteilung Unfallchirurgie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Unfallchirurgie"], "bonus": 15, "minutes": 10080}, {"key": "neurologie", "name": "Fachabteilung Neurologie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Neurologie"], "bonus": 50, "minutes": 10080}, {"key": "neurochirurgie", "name": "Fachabteilung Neurochirurgie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Neurochirurgie"], "bonus": 50, "minutes": 10080}, {"key": "kardiologie", "name": "Fachabteilung Kardiologie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Kardiologie"], "bonus": 50, "minutes": 10080}, {"key": "kardiochirurgie", "name": "Fachabteilung Kardiochirurgie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Kardiochirurgie"], "bonus": 50, "minutes": 10080}, {"key": "paediatrie", "name": "Fachabteilung Pädiatrie", "cost": 35000, "beds": 2, "departments": ["Pädiatrie"], "minutes": 120, "minBeds": 16}, {"key": "bettenhaus", "name": "Bettenhaus mit 10 Betten", "cost": 50000, "beds": 10, "minutes": 90}, {"key": "grosskrankenhaus", "name": "Großkrankenhaus mit 10 weiteren Betten", "cost": 200000, "premium": 50, "beds": 10, "minutes": 10080, "perBuildings": 5}]'::jsonb
WHERE t.key = 'krankenhaus' AND NOT EXISTS (SELECT 1 FROM content_versions v
    WHERE v.kind = 'building-types' AND v.key = t.key);

-- Ein bearbeitetes Krankenhaus bekommt nur dazu, was ihm fehlt. Sonst gäbe es für neue Einsätze keine Fachabteilung.
UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(e.value ORDER BY e.ordinality), '[]')
    FROM jsonb_array_elements('[{"key": "gynaekologie", "name": "Fachabteilung Gynäkologie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Gynäkologie"], "bonus": 50, "minutes": 10080}, {"key": "urologie", "name": "Fachabteilung Urologie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Urologie"], "bonus": 50, "minutes": 10080}, {"key": "neurochirurgie", "name": "Fachabteilung Neurochirurgie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Neurochirurgie"], "bonus": 50, "minutes": 10080}, {"key": "kardiochirurgie", "name": "Fachabteilung Kardiochirurgie", "cost": 70000, "premium": 15, "beds": 2, "departments": ["Kardiochirurgie"], "bonus": 50, "minutes": 10080}, {"key": "grosskrankenhaus", "name": "Großkrankenhaus mit 10 weiteren Betten", "cost": 200000, "premium": 50, "beds": 10, "minutes": 10080, "perBuildings": 5}]'::jsonb) WITH ORDINALITY e
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) x WHERE x ->> 'key' = e.value ->> 'key'))
WHERE t.key = 'krankenhaus' AND EXISTS (SELECT 1 FROM content_versions v
    WHERE v.kind = 'building-types' AND v.key = t.key);

UPDATE mission_templates t SET patients_json = jsonb_set(t.patients_json, '{departments}',
    (t.patients_json -> 'departments') || n.departments::jsonb)
FROM (VALUES
    ('rd-intensivverlegung', '["Neurochirurgie", "Kardiochirurgie"]'),
    ('rth-abseits-verletzt', '["Neurochirurgie"]'),
    ('rth-mehrere-schwerverletzte', '["Neurochirurgie"]'),
    ('rd-sturz-baugeruest', '["Neurochirurgie"]'),
    ('gl-massenkarambolage', '["Neurochirurgie"]')
) AS n (key, departments)
WHERE t.key = n.key AND jsonb_exists(t.patients_json, 'departments') AND NOT EXISTS (SELECT 1 FROM content_versions v
    WHERE v.kind = 'mission-templates' AND v.key = t.key);
