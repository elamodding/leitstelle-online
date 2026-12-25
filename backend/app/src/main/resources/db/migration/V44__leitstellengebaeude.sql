-- Leitstellengebäude: Disponenten arbeiten Einsätze ab, solange ihr Spieler nicht da ist.
ALTER TABLE buildings ADD COLUMN control_kind text CHECK (control_kind IN ('ILS', 'IRLS'));

-- handled zählt für den Tag shift_day nach deutscher Zeit
CREATE TABLE dispatchers (
    id          bigserial PRIMARY KEY,
    building_id bigint      NOT NULL REFERENCES buildings ON DELETE CASCADE,
    name        text        NOT NULL,
    hired_at    timestamptz NOT NULL,
    trained_at  timestamptz NOT NULL,
    shift_day   date,
    handled     int         NOT NULL DEFAULT 0
);
CREATE INDEX dispatchers_building ON dispatchers (building_id);

-- Von einem Disponenten alarmiert. credits enthält den Abzug schon, der Anteil gilt für alles, was später dazukommt.
ALTER TABLE missions ADD COLUMN dispatcher text,
    ADD COLUMN dispatched_at timestamptz,
    ADD COLUMN credits_factor double precision NOT NULL DEFAULT 1;
CREATE INDEX missions_dispatched ON missions (user_id, dispatched_at) WHERE dispatched_at IS NOT NULL;
