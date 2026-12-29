-- Die selbst gewählte Grenze zählt jetzt alle offenen eigenen Einsätze, nicht mehr nur die unbearbeiteten.
ALTER TABLE users RENAME COLUMN max_waiting TO max_open;
