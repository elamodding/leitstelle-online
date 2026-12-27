-- Abrollbehälter, die an einer Einsatzstelle stehen. Sie bleiben dort, bis ein Fahrzeug sie abholt.
CREATE TABLE dropped_containers (
    equipment_id bigint PRIMARY KEY REFERENCES equipment ON DELETE CASCADE,
    mission_id   bigint REFERENCES missions ON DELETE SET NULL,
    geom         geography(Point, 4326) NOT NULL,
    address      text NOT NULL,
    -- Typen, die die Besatzung beim Absetzen in Betrieb nehmen konnte: der Behälter und was auf ihm steht
    usable_types bigint[] NOT NULL,
    dropped_at   timestamptz NOT NULL,
    fetched_by   bigint UNIQUE REFERENCES vehicles ON DELETE SET NULL
);
CREATE INDEX dropped_containers_mission_ix ON dropped_containers (mission_id);

-- Rollcontainer, die auf einem abgesetzten Behälter stehen
ALTER TABLE equipment ADD COLUMN container_id bigint REFERENCES dropped_containers ON DELETE SET NULL;
CREATE INDEX equipment_container_ix ON equipment (container_id);

-- Nach dem Absetzen holt das Fahrzeug auf seiner Wache diesen Behälter und kommt damit zurück.
CREATE TABLE container_errands (
    vehicle_id   bigint PRIMARY KEY REFERENCES vehicles ON DELETE CASCADE,
    equipment_id bigint NOT NULL REFERENCES equipment ON DELETE CASCADE,
    mission_id   bigint NOT NULL REFERENCES missions ON DELETE CASCADE
);
CREATE INDEX container_errands_equipment_ix ON container_errands (equipment_id);
CREATE INDEX container_errands_mission_ix ON container_errands (mission_id);
