-- Von Spielern gebaute Einsätze. OWN: daran arbeitet der Spieler. Alle anderen Zeilen sind eingefrorene Fassungen davon für die Galerie.
CREATE TABLE own_missions (
    id               bigserial PRIMARY KEY,
    user_id          bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    origin_id        bigint      REFERENCES own_missions ON DELETE CASCADE,
    state            text        NOT NULL CHECK (state IN ('OWN', 'PENDING', 'REJECTED', 'APPROVED')),
    data_json        jsonb       NOT NULL,
    reason           text,
    -- Ab hier nur an der Zeile OWN: was dem Einsatz noch fehlt, ob er ins Spiel darf und unter welchem Schlüssel er dort steht.
    problem          text,
    consent          boolean     NOT NULL DEFAULT false,
    consent_asked_at timestamptz,
    template_key     text,
    rewarded         boolean     NOT NULL DEFAULT false,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    CHECK ((state = 'OWN') = (origin_id IS NULL))
);
CREATE INDEX own_missions_user_ix ON own_missions (user_id);
CREATE INDEX own_missions_state_ix ON own_missions (state, updated_at DESC);
-- Je Einsatz höchstens eine freigegebene Fassung und eine, über die noch entschieden wird oder die abgelehnt ist.
CREATE UNIQUE INDEX own_missions_approved_ux ON own_missions (origin_id) WHERE state = 'APPROVED';
CREATE UNIQUE INDEX own_missions_submitted_ux ON own_missions (origin_id) WHERE state IN ('PENDING', 'REJECTED');

-- Aus der Galerie übernommene Einsätze. Sie entstehen bei diesen Spielern.
CREATE TABLE own_mission_adoptions (
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    mission_id bigint      NOT NULL REFERENCES own_missions ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, mission_id)
);
CREATE INDEX own_mission_adoptions_mission_ix ON own_mission_adoptions (mission_id);

CREATE TABLE own_mission_reports (
    mission_id  bigint      NOT NULL REFERENCES own_missions ON DELETE CASCADE,
    reporter_id bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    reason      text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (mission_id, reporter_id)
);
CREATE INDEX own_mission_reports_reporter_ix ON own_mission_reports (reporter_id);

-- Wer gesperrt ist, kann keine Einsätze mehr bauen oder einreichen.
ALTER TABLE users ADD COLUMN own_missions_blocked boolean NOT NULL DEFAULT false;
