-- Steigt bei neuem Passwort oder neuer Rolle. Sitzungen mit älterem Stand werden abgemeldet.
ALTER TABLE users ADD COLUMN session_version int NOT NULL DEFAULT 0;
-- Letzter Lauf der Einsatzgenerierung, damit Pausieren und Tempowechsel keine zusätzlichen Einsätze bringen.
ALTER TABLE users ADD COLUMN last_generated_at timestamptz;
