-- Das MTF Drohne rückt wahlweise mit der Drohne und bis zu 2 Leuten aus oder ohne sie als Mannschaftstransporter mit bis zu 11.
ALTER TABLE vehicles ADD COLUMN drone boolean NOT NULL DEFAULT true;

UPDATE vehicle_types SET min_crew = 2, max_crew = 11, capabilities_json = capabilities_json || '{"droneSeats": 2}' WHERE key = 'mtf-drohne';

-- Auf der Wache gilt sofort, wer neben der Drohne Platz hat. Unterwegs bleibt die Besatzung, bis das Fahrzeug zurück ist.
WITH riders AS (
    SELECT v.id AS vehicle, p.trainings_json, row_number() OVER (PARTITION BY v.id ORDER BY NOT p.trainings_json ? 'drohne', p.id) AS seat
    FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN personnel p ON p.vehicle_id = v.id
    WHERE t.key = 'mtf-drohne' AND v.status IN (2, 6) AND v.current_mission_id IS NULL AND NOT v.school_trip AND v.crew > 2 AND p.course_id IS NULL AND p.trip_vehicle_id IS NULL),
trained AS (
    SELECT vehicle, coalesce(jsonb_object_agg(key, count) FILTER (WHERE key IS NOT NULL), '{}') AS counts
    FROM (SELECT r.vehicle, k.key, count(*) AS count FROM riders r LEFT JOIN jsonb_array_elements_text(r.trainings_json) AS k (key) ON true
          WHERE r.seat <= 2 GROUP BY r.vehicle, k.key) x GROUP BY vehicle)
UPDATE vehicles v SET crew = 2, crew_trainings_json = trained.counts, version = v.version + 1 FROM trained WHERE trained.vehicle = v.id;

-- Freiwillige haben keine feste Besatzung, hier steht, wie viele höchstens mitfahren könnten.
UPDATE vehicles v SET crew = 2, version = v.version + 1,
    crew_trainings_json = (SELECT coalesce(jsonb_object_agg(key, least(value::int, 2)), '{}') FROM jsonb_each_text(v.crew_trainings_json))
FROM vehicle_types t, buildings b
WHERE t.id = v.type_id AND b.id = v.building_id AND t.key = 'mtf-drohne' AND b.volunteer AND v.status IN (2, 6) AND v.current_mission_id IS NULL AND NOT v.school_trip AND v.crew > 2;
