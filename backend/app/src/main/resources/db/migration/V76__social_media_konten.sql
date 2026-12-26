-- Konten für Videos und Bilder: Geld spielt keine Rolle, und in keiner Statistik zählen sie mit.
ALTER TABLE users ADD COLUMN social boolean NOT NULL DEFAULT false,
    -- Eine temporäre Sitzung ist ein eigenes, verstecktes Konto mit einer Kopie der Wachen. Es verschwindet mit ihr.
    ADD COLUMN session_owner_id bigint UNIQUE REFERENCES users ON DELETE CASCADE,
    ADD COLUMN session_name text,
    ADD COLUMN session_until timestamptz,
    ADD CONSTRAINT users_session_check CHECK (session_owner_id IS NULL OR social AND session_name IS NOT NULL AND session_until IS NOT NULL);
CREATE INDEX users_social ON users (id) WHERE social;

-- Beim Löschen einer Kopie sucht die Datenbank je Fahrzeug, Wache und Einsatz nach Verweisen. Ohne diese Indizes liest sie dafür ganze Tabellen.
CREATE INDEX crew_calls_vehicle_ix ON crew_calls (vehicle_id);
CREATE INDEX radio_messages_vehicle_ix ON radio_messages (vehicle_id);
CREATE INDEX radio_messages_mission_ix ON radio_messages (mission_id) WHERE mission_id IS NOT NULL;
CREATE INDEX radio_talks_vehicle_ix ON radio_talks (vehicle_id) WHERE vehicle_id IS NOT NULL;
CREATE INDEX radio_talks_mission_ix ON radio_talks (mission_id) WHERE mission_id IS NOT NULL;
CREATE INDEX mission_persons_target_ix ON mission_persons (target_building_id) WHERE target_building_id IS NOT NULL;
CREATE INDEX campaigns_building_ix ON campaigns (building_id);
