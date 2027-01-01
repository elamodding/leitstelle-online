-- Gefahrene Strecke in Metern, insgesamt und beim letzten Werkstattbesuch.
ALTER TABLE vehicles ADD COLUMN odometer_m BIGINT NOT NULL DEFAULT 0;
ALTER TABLE vehicles ADD COLUMN serviced_m BIGINT NOT NULL DEFAULT 0;

-- Dieses Reservefahrzeug springt so lange ein. Ohne Fremdschlüssel, damit das Eintragen die Reserve nicht sperrt.
ALTER TABLE restocks ADD COLUMN stand_in BIGINT;
CREATE INDEX restocks_stand_in ON restocks (stand_in) WHERE stand_in IS NOT NULL;
