-- Auf jedem Einsatzleitwagen der Feuerwehr sitzt mindestens ein Zugführer. Neue Installationen bekommen das aus seed/vehicle-types.json.
UPDATE vehicle_types SET required_trainings_json = required_trainings_json || '[{"key": "zugfuehrer", "count": 1}]'::jsonb
WHERE key IN ('elw-1', 'elw-2', 'elw-drohne', 'elw-2-drohne', 'elw-atf') AND required_trainings_json IS NOT NULL
  AND NOT required_trainings_json @> '[{"key": "zugfuehrer"}]';

-- Vorhandene Einsatzleitwagen bleiben einsatzbereit: Wo der Zugführer fehlt, hat einer aus der Besatzung den Lehrgang schon.
WITH chosen AS (
    SELECT DISTINCT ON (v.id) p.id
    FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN buildings b ON b.id = v.building_id JOIN personnel p ON p.vehicle_id = v.id
    WHERE t.key IN ('elw-1', 'elw-2', 'elw-drohne', 'elw-2-drohne', 'elw-atf') AND NOT b.volunteer
      AND NOT EXISTS (SELECT 1 FROM personnel o WHERE o.vehicle_id = v.id AND o.trainings_json ? 'zugfuehrer'
                          AND o.course_id IS NULL AND o.trip_vehicle_id IS NULL)
    ORDER BY v.id, p.course_id IS NOT NULL OR p.trip_vehicle_id IS NOT NULL, p.trainings_json ? 'zugfuehrer', NOT p.trainings_json ? 'agt', p.id)
UPDATE personnel SET trainings_json = trainings_json || '["zugfuehrer"]'::jsonb WHERE id IN (SELECT id FROM chosen);

-- Bei Freiwilligen kommt nur ein Teil der Leute, deshalb mehrere je Einsatzleitwagen.
WITH wanted AS (
    SELECT b.id, 2 * count(*) + 1 - (SELECT count(*) FROM personnel p WHERE p.building_id = b.id AND p.trainings_json ? 'zugfuehrer') AS missing
    FROM buildings b JOIN vehicles v ON v.building_id = b.id JOIN vehicle_types t ON t.id = v.type_id
    WHERE t.key IN ('elw-1', 'elw-2', 'elw-drohne', 'elw-2-drohne', 'elw-atf') AND b.volunteer GROUP BY b.id),
ranked AS (
    SELECT p.id, w.missing, row_number() OVER (PARTITION BY p.building_id ORDER BY p.course_id IS NOT NULL, NOT p.trainings_json ? 'agt', p.id) AS place
    FROM personnel p JOIN wanted w ON w.id = p.building_id WHERE NOT p.trainings_json ? 'zugfuehrer')
UPDATE personnel SET trainings_json = trainings_json || '["zugfuehrer"]'::jsonb WHERE id IN (SELECT id FROM ranked WHERE place <= missing);

-- Die Fahrzeuge merken sich, was ihre Besatzung kann, auf der Wache einer Freiwilligen Feuerwehr, was sie höchstens könnte.
UPDATE vehicles v SET crew_trainings_json = v.crew_trainings_json || jsonb_build_object('zugfuehrer', n.count), version = v.version + 1
FROM (SELECT v.id, least(v.crew, count(p.id)) AS count
      FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN buildings b ON b.id = v.building_id
          JOIN personnel p ON p.trainings_json ? 'zugfuehrer' AND p.course_id IS NULL AND p.trip_vehicle_id IS NULL
              AND (p.vehicle_id = v.id OR b.volunteer AND v.status IN (2, 6) AND p.building_id = b.id)
      WHERE t.key IN ('elw-1', 'elw-2', 'elw-drohne', 'elw-2-drohne', 'elw-atf') AND v.crew > 0 GROUP BY v.id) n
WHERE n.id = v.id AND coalesce((v.crew_trainings_json ->> 'zugfuehrer')::int, 0) <> n.count;
