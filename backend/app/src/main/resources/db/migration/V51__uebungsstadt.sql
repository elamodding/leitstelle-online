-- Stand des Kontos vor der Übungsstadt. Solange er gesetzt ist, übt der Spieler, am Ende gilt er wieder.
ALTER TABLE users ADD COLUMN practice_json jsonb;
