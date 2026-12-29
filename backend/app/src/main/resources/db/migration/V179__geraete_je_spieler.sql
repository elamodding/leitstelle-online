-- Das Team sieht die Geräte jetzt auch bei jedem einzelnen Spieler. Wer vorher zugestimmt hat, wusste davon nichts und wird noch einmal gefragt.
-- Bis zur neuen Antwort zählen seine Geräte wie bisher nur in den Statistiken mit.
ALTER TABLE device_consents ADD COLUMN personal boolean NOT NULL DEFAULT false;
UPDATE device_consents SET personal = true WHERE allowed IS NOT TRUE;
UPDATE device_consents SET asked_at = now() - interval '365 days' WHERE allowed;
ALTER TABLE device_consents ALTER COLUMN personal SET DEFAULT true;
