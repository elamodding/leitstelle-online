-- Merkt sich, ob an der jetzigen Lage schon mit allen Kräften gearbeitet wurde. Danach richtet sich die Vergütung beim Schließen durch ein Update.
ALTER TABLE missions ADD COLUMN begun boolean NOT NULL DEFAULT false;
UPDATE missions SET begun = true
WHERE state = 'OPEN' AND (work_ends_at IS NOT NULL OR started_at IS NOT NULL AND previous_keyword IS NULL AND jsonb_array_length(coalesce(phases_json, '[]')) = 0);
