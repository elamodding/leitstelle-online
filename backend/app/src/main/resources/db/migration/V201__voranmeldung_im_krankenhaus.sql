-- Der Bereich, der für den angemeldeten Patienten bereitsteht, und ob er trotz Abmeldung in die Klinik kam.
ALTER TABLE mission_persons ADD COLUMN announced_station text, ADD COLUMN forced boolean NOT NULL DEFAULT false;
CREATE INDEX mission_persons_announced_ix ON mission_persons (building_id) WHERE announced_station IS NOT NULL AND state IN ('TRANSPORT', 'HANDOVER');

-- Bis dahin möchte die Klinik keine weiteren Notfälle.
ALTER TABLE clinics ADD COLUMN closed_until timestamptz, ADD COLUMN closed_reason text;
