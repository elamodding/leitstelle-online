-- Brandwache nach einem größeren Brand: eigene Wahl für diesen Einsatz, NULL folgt der Einstellung des Spielers.
ALTER TABLE missions ADD COLUMN fire_watch boolean;
-- Nachschau, bei der das Feuer wieder aufflammt.
ALTER TABLE missions ADD COLUMN flares boolean NOT NULL DEFAULT false;
