-- Weiteralarmiert: Einsatz, zu dem ein gebundenes Fahrzeug fährt, sobald es dort frei wird, wo es gerade ist.
ALTER TABLE vehicles ADD COLUMN next_mission_id bigint REFERENCES missions (id) ON DELETE SET NULL;
CREATE INDEX vehicles_next_mission_ix ON vehicles (next_mission_id) WHERE next_mission_id IS NOT NULL;
