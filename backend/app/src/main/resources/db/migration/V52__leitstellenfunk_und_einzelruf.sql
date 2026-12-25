-- Mit einem Leitstellengebäude nehmen die Kollegen dort einen Teil der Sprechwünsche an. Das Gespräch läuft Satz für Satz.
ALTER TABLE radio_messages ADD COLUMN control boolean NOT NULL DEFAULT false;
CREATE TABLE radio_talks (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    vehicle_id bigint NOT NULL REFERENCES vehicles ON DELETE CASCADE,
    mission_id bigint REFERENCES missions ON DELETE SET NULL,
    step       int    NOT NULL DEFAULT 0,
    report     text   NOT NULL
);

-- Einzelruf: Eine Besatzung ruft bei einer schwierigen Lage die Leitstelle an und fragt nach.
CREATE TABLE crew_calls (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    mission_id bigint      NOT NULL REFERENCES missions ON DELETE CASCADE,
    vehicle_id bigint      NOT NULL REFERENCES vehicles ON DELETE CASCADE,
    kind       text        NOT NULL CHECK (kind IN ('ARRIVAL', 'MISSING')),
    subject    text        NOT NULL,
    opening    text        NOT NULL,
    talk_json  jsonb       NOT NULL DEFAULT '[]',
    state      text        NOT NULL DEFAULT 'RINGING' CHECK (state IN ('RINGING', 'ACTIVE', 'DONE', 'MISSED')),
    rating     text        CHECK (rating IN ('RIGHT', 'VAGUE', 'WRONG')),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL
);
CREATE INDEX crew_calls_user_ix ON crew_calls (user_id, created_at DESC);
CREATE INDEX crew_calls_mission_ix ON crew_calls (mission_id);
