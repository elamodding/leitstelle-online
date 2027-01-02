-- Voralarm: Die Besatzung macht sich schon fertig und wartet höchstens turnout.prealertMinutes am Fahrzeug.
ALTER TABLE vehicles ADD COLUMN prealert_ready timestamptz, ADD COLUMN prealert_until timestamptz;
