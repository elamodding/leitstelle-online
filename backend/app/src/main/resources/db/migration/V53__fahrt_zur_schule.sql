-- Ein Fahrzeug bringt die Teilnehmer zur Schule, wartet dort im Status 6 und fährt sie danach heim. course_id fehlt auf dem Heimweg.
ALTER TABLE vehicles ADD COLUMN school_trip boolean NOT NULL DEFAULT false;
ALTER TABLE vehicles ADD COLUMN course_id bigint REFERENCES courses ON DELETE SET NULL;
CREATE INDEX vehicles_course_ix ON vehicles (course_id) WHERE course_id IS NOT NULL;

-- Wer mit welchem Fahrzeug unterwegs ist. Bis zur Rückkehr fehlt die Person auf der Wache.
ALTER TABLE personnel ADD COLUMN trip_vehicle_id bigint REFERENCES vehicles ON DELETE SET NULL;
CREATE INDEX personnel_trip_ix ON personnel (trip_vehicle_id) WHERE trip_vehicle_id IS NOT NULL;
