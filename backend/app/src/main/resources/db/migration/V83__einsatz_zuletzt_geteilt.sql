-- Zeitpunkt der letzten Freigabe oder ihrer Rücknahme. Ab da läuft die Frist, nach der ein liegen gebliebener Einsatz verschwindet, neu.
ALTER TABLE missions ADD COLUMN shared_changed_at timestamptz;
UPDATE missions SET shared_changed_at = now() WHERE state = 'OPEN' AND alliance_id IS NOT NULL AND NOT major;
