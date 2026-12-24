-- Pumpenleistung der Löschfahrzeuge und Einsätze, bei denen sie zählt.
-- Tempo der Abarbeitung: Mehr Pumpenleistung als nötig macht das Abpumpen schneller. work_remaining_ms gilt für Tempo 1.
ALTER TABLE missions ADD COLUMN work_speed double precision NOT NULL DEFAULT 1;

-- Auch bearbeitete Fahrzeuge bekommen eine Pumpenleistung, ein schon eingetragener Wert bleibt.
UPDATE vehicle_types t SET capabilities_json = jsonb_build_object('pump', n.pump) || t.capabilities_json
FROM (VALUES
    ('tsf-w', 1000),
    ('lf-20', 2000),
    ('hlf-20', 2000),
    ('tsf', 1000),
    ('klf', 1000),
    ('mlf', 1000),
    ('lf-8-6', 800),
    ('lf-10', 1000),
    ('lf-16-12', 1600),
    ('lf-16-ts', 2400),
    ('lf-20-kats', 3000),
    ('lf-24', 2400),
    ('hlf-10', 1000),
    ('tlf-2000', 1000),
    ('tlf-3000', 2000),
    ('tlf-4000', 2000),
    ('tlf-16-25', 1600),
    ('tlf-24-50', 2400)
) AS n (key, pump) WHERE t.key = n.key;

-- Im Admin-Bereich bearbeitete Einsätze bleiben, wie sie sind.
UPDATE mission_templates t SET requirements_json = t.requirements_json || jsonb_build_array(jsonb_build_object(
    'type', 'capability', 'key', 'pump', 'label', 'Liter pro Minute Pumpenleistung', 'amount', n.amount))
FROM (VALUES
    ('h1-wasser-keller', 800),
    ('sai-unwetter-keller', 1000),
    ('thw-wasser-flaeche', 10000),
    ('thw-deichsicherung', 15000),
    ('gl-hochwasser-ortschaft', 15000)
) AS n (key, amount)
WHERE t.key = n.key AND NOT EXISTS (SELECT 1 FROM content_versions v
    WHERE v.kind = 'mission-templates' AND v.key = t.key);
