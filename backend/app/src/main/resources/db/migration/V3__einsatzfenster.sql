-- Phase 2: Eskalation, Nachforderungen und Rückmeldungen.

-- NULL heißt: noch nie befüllt. Der SeedLoader trägt dann die mitgelieferten Werte nach. Danach gehören die
-- Werte dem Admin-Bereich und bleiben bei Updates unangetastet (eine leere Liste schaltet die Funktion ab).
ALTER TABLE mission_templates ADD COLUMN escalations_json jsonb;
ALTER TABLE mission_templates ADD COLUMN reinforcements_json jsonb;

-- Beim Entstehen ausgewürfelt, dem Client nie gezeigt. Nach dem Eintreten wieder NULL.
ALTER TABLE missions ADD COLUMN escalates_to text;
ALTER TABLE missions ADD COLUMN reinforcement_json jsonb;

-- Verlauf im Einsatz. Ohne user_id stammt die Meldung vom Spiel (Eskalation, Nachforderung).
CREATE TABLE mission_reports (
    id         bigserial PRIMARY KEY,
    mission_id bigint      NOT NULL REFERENCES missions ON DELETE CASCADE,
    user_id    bigint      REFERENCES users ON DELETE CASCADE,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL
);
CREATE INDEX mission_reports_mission_ix ON mission_reports (mission_id, id DESC);
