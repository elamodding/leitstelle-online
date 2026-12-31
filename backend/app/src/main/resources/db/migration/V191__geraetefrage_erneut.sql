-- Das Team kann einem einzelnen Spieler die Frage nach den technischen Daten noch einmal stellen. Gesetzt, bis das Spiel sie gezeigt hat.
ALTER TABLE device_consents ADD COLUMN requested_at timestamptz;
-- Wen das Team fragt, bevor das Spiel es selbst getan hat, der hat die Frage noch nicht gesehen.
ALTER TABLE device_consents ALTER COLUMN asked_at DROP NOT NULL;
