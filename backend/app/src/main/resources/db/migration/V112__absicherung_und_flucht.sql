-- Absicherungen binden ihre Fahrzeuge nach der Uhr, Booster kürzen sie nicht
ALTER TABLE missions ADD COLUMN guard boolean NOT NULL DEFAULT false;

-- Fluchtweg einer Verfolgungsfahrt mit Fahrplan
ALTER TABLE missions ADD COLUMN flight_json jsonb;
