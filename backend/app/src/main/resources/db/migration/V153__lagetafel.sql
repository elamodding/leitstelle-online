-- Lagetafel: Abschnitte einer langen Einsatzstelle, auf die die Spieler ihre Fahrzeuge verteilen.
CREATE TABLE mission_boards (
    mission_id    bigint PRIMARY KEY REFERENCES missions (id) ON DELETE CASCADE,
    theme         text        NOT NULL,
    needs         integer[]   NOT NULL,
    covered_ms    bigint      NOT NULL DEFAULT 0,
    rate          double precision NOT NULL DEFAULT 0,
    since         timestamptz NOT NULL,
    started_at    timestamptz NOT NULL,
    hot_section   integer,
    next_shift_at timestamptz NOT NULL,
    tasks_made    integer     NOT NULL DEFAULT 0
);
COMMENT ON COLUMN mission_boards.needs IS 'Bedarf je Abschnitt in der Reihenfolge des Themas';
COMMENT ON COLUMN mission_boards.hot_section IS 'Abschnitt, in dem zuletzt etwas passiert ist';
COMMENT ON COLUMN mission_boards.covered_ms IS 'gedeckte Zeit bis since, mit dem Anteil des gedeckten Bedarfs gewichtet';

CREATE TABLE mission_board_units (
    mission_id bigint  NOT NULL REFERENCES mission_boards (mission_id) ON DELETE CASCADE,
    vehicle_id bigint  NOT NULL REFERENCES vehicles (id) ON DELETE CASCADE,
    section    integer NOT NULL,
    PRIMARY KEY (mission_id, vehicle_id)
);
CREATE INDEX mission_board_units_vehicle ON mission_board_units (vehicle_id);

-- Kleine Aufgaben auf der Lagetafel. Wer eine übernimmt, hat sie für kurze Zeit für sich.
CREATE TABLE mission_tasks (
    id          bigserial PRIMARY KEY,
    mission_id  bigint      NOT NULL REFERENCES mission_boards (mission_id) ON DELETE CASCADE,
    kind        text        NOT NULL,
    puzzle_json jsonb,
    state       text        NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'TAKEN', 'DONE')),
    user_id     bigint      REFERENCES users (id) ON DELETE SET NULL,
    taken_until timestamptz,
    attempts    integer     NOT NULL DEFAULT 0,
    done_at     timestamptz,
    credits     bigint      NOT NULL DEFAULT 0
);
CREATE INDEX mission_tasks_mission ON mission_tasks (mission_id);
COMMENT ON COLUMN mission_tasks.credits IS 'gezahlt, nur bezahlte Aufgaben zählen für die Grenze je Tag';
CREATE INDEX mission_tasks_user ON mission_tasks (user_id, done_at) WHERE done_at IS NOT NULL;
