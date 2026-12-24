-- Ein Fahrzeug lässt sich für mehrere Einsätze nacheinander weiteralarmieren. Die Reihenfolge steht in position.
CREATE TABLE vehicle_queue (
    vehicle_id bigint NOT NULL REFERENCES vehicles (id) ON DELETE CASCADE,
    mission_id bigint NOT NULL REFERENCES missions (id) ON DELETE CASCADE,
    position   bigint GENERATED ALWAYS AS IDENTITY,
    PRIMARY KEY (vehicle_id, mission_id)
);
CREATE INDEX vehicle_queue_mission_ix ON vehicle_queue (mission_id);

INSERT INTO vehicle_queue (vehicle_id, mission_id)
SELECT id, next_mission_id FROM vehicles WHERE next_mission_id IS NOT NULL ORDER BY id;

ALTER TABLE vehicles DROP COLUMN next_mission_id;
