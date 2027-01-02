-- Auf jedem Rettungswagen sitzt mindestens ein Notfallsanitäter. Neue Installationen bekommen das aus seed/vehicle-types.json.
UPDATE vehicle_types SET required_trainings_json = coalesce(required_trainings_json, '[]') || '[{"key": "notfallsanitaeter", "count": 1}]'::jsonb
WHERE key = 'rtw' AND NOT coalesce(required_trainings_json, '[]') @> '[{"key": "notfallsanitaeter"}]';

-- Das Grundpersonal neuer Wachen bringt Notfallsanitäter mit. Im Admin-Bereich geändertes Grundpersonal bleibt.
UPDATE building_types SET properties_json = jsonb_set(properties_json, '{staff}',
    '[{"count": 2, "trainings": ["notfallsanitaeter"]}, {"count": 2, "trainings": []}]')
WHERE key = 'rettungswache' AND properties_json -> 'staff' = '[{"count": 4, "trainings": []}]';
UPDATE building_types SET properties_json = jsonb_set(properties_json, '{staff}',
    '[{"count": 3, "trainings": ["notfallsanitaeter"]}, {"count": 9, "trainings": []}]')
WHERE key = 'seg-standort' AND properties_json -> 'staff' = '[{"count": 12, "trainings": []}]';

-- Ebenso die Ausbauten, mit denen eine Feuerwache oder ein Krankenhaus Rettungswagen bekommt.
UPDATE building_types SET extensions_json = (
    SELECT jsonb_agg(CASE WHEN e ->> 'key' = 'rettungsdienst' AND NOT e ? 'trained' THEN e || '{"trained": [{"key": "notfallsanitaeter", "count": 3}]}'
                          WHEN e ->> 'key' = 'rettungswache' AND NOT e ? 'trained' THEN e || '{"trained": [{"key": "notfallsanitaeter", "count": 2}]}'
                          ELSE e END ORDER BY o)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY x(e, o))
WHERE key = 'feuerwache' AND extensions_json @> '[{"key": "rettungsdienst"}]' OR key = 'krankenhaus' AND extensions_json @> '[{"key": "rettungswache"}]';

-- Vorhandene Rettungswagen bleiben einsatzbereit: Wo er fehlt, hat einer aus der Besatzung den Lehrgang schon.
WITH chosen AS (
    SELECT DISTINCT ON (v.id) p.id
    FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN buildings b ON b.id = v.building_id JOIN personnel p ON p.vehicle_id = v.id
    WHERE t.key = 'rtw' AND NOT b.volunteer
      AND NOT EXISTS (SELECT 1 FROM personnel o WHERE o.vehicle_id = v.id AND o.trainings_json ? 'notfallsanitaeter'
                          AND o.course_id IS NULL AND o.trip_vehicle_id IS NULL)
      -- Wer den Lehrgang gerade macht, hat ihn danach von selbst.
      AND NOT EXISTS (SELECT 1 FROM courses c JOIN trainings n ON n.id = c.training_id WHERE c.id = p.course_id AND n.key = 'notfallsanitaeter')
    ORDER BY v.id, p.course_id IS NOT NULL OR p.trip_vehicle_id IS NOT NULL, p.trainings_json ? 'notfallsanitaeter', p.id)
UPDATE personnel SET trainings_json = trainings_json || '["notfallsanitaeter"]'::jsonb
WHERE id IN (SELECT id FROM chosen) AND NOT trainings_json ? 'notfallsanitaeter';

-- So viele wie Rettungswagen, auch wenn einer gerade keine eigene Besatzung hat oder verliehen ist, und mindestens so viele wie in
-- einer neuen Wache.
-- Bei Freiwilligen kommt nur ein Teil der Leute, deshalb dort mehrere je Wagen, und so viele wie Wagen müssen jetzt schon da sein.
WITH ambulances AS (
    SELECT b.id, b.volunteer, count(t.id) + (SELECT count(*) FROM vehicle_loans l JOIN vehicles v ON v.id = l.vehicle_id
               JOIN vehicle_types t ON t.id = v.type_id AND t.key = 'rtw' WHERE l.home_id = b.id AND v.building_id <> b.id) AS count,
           CASE WHEN k.key = 'seg-standort' OR k.key = 'feuerwache' AND b.extensions_json ? 'rettungsdienst' THEN 3
                WHEN k.key = 'rettungswache' OR k.key = 'krankenhaus' AND b.extensions_json ? 'rettungswache' THEN 2 ELSE 0 END AS least
    FROM buildings b JOIN building_types k ON k.id = b.type_id LEFT JOIN vehicles v ON v.building_id = b.id
        LEFT JOIN vehicle_types t ON t.id = v.type_id AND t.key = 'rtw'
    WHERE b.alliance_id IS NULL GROUP BY b.id, b.volunteer, k.key),
learning AS (
    SELECT p.id FROM personnel p JOIN courses c ON c.id = p.course_id JOIN trainings n ON n.id = c.training_id AND n.key = 'notfallsanitaeter'),
wanted AS (
    SELECT a.id, greatest(greatest(a.least, CASE WHEN a.volunteer AND a.count > 0 THEN 2 * a.count + 1 ELSE a.count END)
        - (SELECT count(*) FROM personnel p WHERE p.building_id = a.id
            AND (p.trainings_json ? 'notfallsanitaeter' OR p.id IN (SELECT id FROM learning))),
        CASE WHEN a.volunteer THEN a.count - (SELECT count(*) FROM personnel p WHERE p.building_id = a.id
            AND p.trainings_json ? 'notfallsanitaeter' AND p.course_id IS NULL AND p.trip_vehicle_id IS NULL) ELSE 0 END) AS missing
    FROM ambulances a WHERE a.least + a.count > 0),
ranked AS (
    SELECT p.id, w.missing, row_number() OVER (PARTITION BY p.building_id ORDER BY p.vehicle_id IS NOT NULL,
        p.course_id IS NOT NULL OR p.trip_vehicle_id IS NOT NULL, p.id) AS place
    FROM personnel p JOIN wanted w ON w.id = p.building_id
    WHERE NOT p.trainings_json ? 'notfallsanitaeter' AND p.id NOT IN (SELECT id FROM learning))
UPDATE personnel SET trainings_json = trainings_json || '["notfallsanitaeter"]'::jsonb WHERE id IN (SELECT id FROM ranked WHERE place <= missing);

-- Die Fahrzeuge merken sich, was ihre Besatzung kann, auf einer ehrenamtlichen Wache, was sie höchstens könnte.
UPDATE vehicles v SET crew_trainings_json = v.crew_trainings_json || jsonb_build_object('notfallsanitaeter', n.count), version = v.version + 1
FROM (SELECT v.id, least(v.crew, count(p.id)) AS count
      FROM vehicles v JOIN buildings b ON b.id = v.building_id JOIN building_types k ON k.id = b.type_id
          JOIN personnel p ON p.trainings_json ? 'notfallsanitaeter' AND p.course_id IS NULL AND p.trip_vehicle_id IS NULL
              AND (p.vehicle_id = v.id OR b.volunteer AND v.status IN (2, 6) AND p.building_id = b.id)
      WHERE v.crew > 0 AND (k.key IN ('rettungswache', 'seg-standort') OR b.extensions_json ?| ARRAY['rettungsdienst', 'rettungswache']
          OR EXISTS (SELECT 1 FROM vehicles r JOIN vehicle_types t ON t.id = r.type_id WHERE r.building_id = b.id AND t.key = 'rtw'))
      GROUP BY v.id) n
WHERE n.id = v.id AND coalesce((v.crew_trainings_json ->> 'notfallsanitaeter')::int, 0) <> n.count;
