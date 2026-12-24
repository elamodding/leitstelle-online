-- Freiwillige Feuerwehr: Wer mitfährt, entscheidet sich bei jedem Alarm neu. Findet sich keine ausreichende
-- Besatzung, bleibt das Fahrzeug bis zu diesem Zeitpunkt im Status 6.
ALTER TABLE vehicles ADD COLUMN unavailable_until timestamptz;
-- Ersetzt durch volunteer.available: Der Zufall gilt jetzt für alle Leute der Wache, nicht mehr nur für AGT.
DELETE FROM game_settings WHERE key = 'volunteer.breathingReady';
