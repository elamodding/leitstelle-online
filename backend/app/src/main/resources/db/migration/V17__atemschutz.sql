-- Ausbildung zum Atemschutzgeräteträger (AGT). Wer schon da ist, hat sie, neu Angeworbene machen den Lehrgang.
UPDATE personnel p SET trainings_json = p.trainings_json || '["agt"]'::jsonb
FROM buildings b JOIN building_types t ON t.id = b.type_id
WHERE b.id = p.building_id AND t.org = 'fire' AND NOT p.trainings_json ? 'agt';

UPDATE vehicles v SET crew_trainings_json = v.crew_trainings_json || jsonb_build_object('agt', v.crew),
    version = v.version + 1
FROM vehicle_types t WHERE t.id = v.type_id AND t.org = 'fire' AND v.crew > 0;

-- Das Grundpersonal neuer Feuerwachen bringt die Ausbildung mit.
UPDATE building_types SET properties_json = jsonb_set(properties_json, '{staff}', (
    SELECT jsonb_agg(CASE WHEN s -> 'trainings' ? 'agt' THEN s
        ELSE jsonb_set(s, '{trainings}', coalesce(s -> 'trainings', '[]'::jsonb) || '["agt"]'::jsonb) END)
    FROM jsonb_array_elements(properties_json -> 'staff') s))
WHERE org = 'fire' AND jsonb_array_length(coalesce(properties_json -> 'staff', '[]'::jsonb)) > 0;

-- Unterbesetzte Fahrzeuge dürfen jetzt ausrücken, solange die vorgeschriebenen Fachkräfte dabei sind.
UPDATE vehicles v SET status = 2, version = v.version + 1
FROM vehicle_types t
WHERE t.id = v.type_id AND v.status = 6 AND NOT v.out_of_service AND v.crew > 0
  AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements(coalesce(t.required_trainings_json, '[]'::jsonb)) n
    WHERE coalesce((v.crew_trainings_json ->> (n ->> 'key'))::int, 0) < (n ->> 'count')::int);

-- Im Admin-Bereich bearbeitete Einsätze bleiben, wie sie sind.
UPDATE mission_templates t SET requirements_json = t.requirements_json || jsonb_build_array(jsonb_build_object(
    'type', 'training', 'key', 'agt', 'count', n.count))
FROM (VALUES
    ('b2-pkw', 2),
    ('b1-kochstelle', 2),
    ('b1-schuppen', 4),
    ('b1-brandstiftung', 2),
    ('sai-winter-adventskranz', 2),
    ('sai-halloween-kuerbis', 2),
    ('sai-neujahr-balkon', 2),
    ('b2-zimmer', 4),
    ('b3-keller', 8),
    ('b3-wohnhaus', 8),
    ('gg-austritt-betrieb', 4),
    ('b4-recyclinghof', 8),
    ('b4-lagerhalle', 12),
    ('gl-industriebrand', 24)
) AS n (key, count)
WHERE t.key = n.key AND NOT EXISTS (SELECT 1 FROM content_versions v
    WHERE v.kind = 'mission-templates' AND v.key = t.key);
