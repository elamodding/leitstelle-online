-- Wem das Fahrzeug beim Alarm gehörte. Verkaufte und verliehene Fahrzeuge nehmen ihre Einsätze nicht mit.
ALTER TABLE mission_vehicles ADD COLUMN user_id bigint REFERENCES users ON DELETE SET NULL;
UPDATE mission_vehicles mv SET user_id = v.user_id FROM vehicles v WHERE v.id = mv.vehicle_id;
CREATE INDEX mission_vehicles_user_ix ON mission_vehicles (user_id);

-- Vom Team genommen. Die Zeile bleibt, sonst käme die Auszeichnung von selbst wieder.
ALTER TABLE user_medals ADD COLUMN revoked_at timestamptz;
