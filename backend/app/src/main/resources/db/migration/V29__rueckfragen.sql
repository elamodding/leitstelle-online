-- Reicht die Beschreibung einer Aktion nicht aus, stellt die KI (oder das Regelwerk) Rückfragen. ASKED wartet auf
-- Antworten, ANSWERED ist beantwortet oder verfallen. Beides zählt weiter als Bewertung des Tages.
ALTER TABLE campaigns DROP CONSTRAINT campaigns_state_check;
ALTER TABLE campaigns ADD CONSTRAINT campaigns_state_check
    CHECK (state IN ('RUNNING', 'DONE', 'REJECTED', 'ASKED', 'ANSWERED'));
ALTER TABLE campaigns ADD COLUMN questions text[];
