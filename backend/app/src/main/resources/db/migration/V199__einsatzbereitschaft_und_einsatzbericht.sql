-- Nach einem Einsatz füllt ein Fahrzeug Wasser auf, tauscht Schläuche und Atemschutzgeräte oder wird desinfiziert.
-- Ohne Ende ist es noch nicht wieder auf der Wache.
CREATE TABLE restocks (
    vehicle_id bigint PRIMARY KEY REFERENCES vehicles ON DELETE CASCADE,
    work       text[] NOT NULL,
    ends_at    timestamptz
);

-- Für den Einsatzbericht: wann ein Fahrzeug wirklich ausgerückt und angekommen ist. Ältere Einsätze kennen nur die geplante Ankunft.
ALTER TABLE mission_vehicles ADD COLUMN departed_at timestamptz, ADD COLUMN on_site_at timestamptz;

-- Die letzten Einsätze, an denen jemand beteiligt war. Ersetzt den Index, der nur den Spieler kannte.
CREATE INDEX mission_vehicles_user_alarmed_ix ON mission_vehicles (user_id, alarmed_at);
DROP INDEX mission_vehicles_user_ix;
