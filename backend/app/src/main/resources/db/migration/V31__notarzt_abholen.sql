-- Ohne eigenen Notarzt fährt das Fahrzeug bei Alarm über das nächste Krankenhaus.
-- doctor_pickup: vom Spieler gewählt, doctor_due: Ende des Halts am Krankenhaus, doctor_aboard: Notarzt ist geliehen.
ALTER TABLE vehicles ADD COLUMN doctor_pickup boolean NOT NULL DEFAULT false;
ALTER TABLE vehicles ADD COLUMN doctor_due timestamptz;
ALTER TABLE vehicles ADD COLUMN doctor_aboard boolean NOT NULL DEFAULT false;
