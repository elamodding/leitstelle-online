-- Als Reserve markierte Fahrzeuge fahren nur, wenn der Spieler sie selbst auswählt.
ALTER TABLE vehicles ADD COLUMN reserve boolean NOT NULL DEFAULT false;
