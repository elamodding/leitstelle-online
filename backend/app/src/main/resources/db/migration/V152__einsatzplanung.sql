-- Aufträge mit festem Beginn: Der Spieler nimmt sie vorher an und teilt Fahrzeuge ein.
CREATE TABLE mission_plans (
    id           bigserial PRIMARY KEY,
    user_id      bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    building_id  bigint      REFERENCES buildings (id) ON DELETE SET NULL,
    template_key text        NOT NULL,
    geom         geography(Point, 4326) NOT NULL,
    address      text        NOT NULL,
    starts_at    timestamptz NOT NULL,
    minutes      integer     NOT NULL CHECK (minutes >= 0),
    accepted     boolean     NOT NULL DEFAULT false,
    first_shift  bigint[]    NOT NULL DEFAULT '{}',
    second_shift bigint[]    NOT NULL DEFAULT '{}',
    created_at   timestamptz NOT NULL DEFAULT now(),
    mission_id   bigint      REFERENCES missions (id) ON DELETE CASCADE,
    begun_at     timestamptz,
    going        bigint[]    NOT NULL DEFAULT '{}',
    waiting      bigint[]
);
COMMENT ON COLUMN mission_plans.minutes IS '0 = so lange, wie die Vorlage dauert (Krankentransport)';
COMMENT ON COLUMN mission_plans.mission_id IS 'gesetzt, sobald der Auftrag begonnen hat und noch Fahrzeuge fehlen';
COMMENT ON COLUMN mission_plans.waiting IS 'fahren noch einen Patienten; NULL = noch gar nicht alarmiert';
CREATE INDEX mission_plans_mission ON mission_plans (mission_id) WHERE mission_id IS NOT NULL;
CREATE INDEX mission_plans_user ON mission_plans (user_id, starts_at);
CREATE INDEX mission_plans_building ON mission_plans (building_id);

-- Ablösung in einem laufenden Einsatz, je Spieler für seine eigenen Fahrzeuge.
CREATE TABLE mission_reliefs (
    id         bigserial PRIMARY KEY,
    mission_id bigint      NOT NULL REFERENCES missions (id) ON DELETE CASCADE,
    user_id    bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    due_at     timestamptz NOT NULL,
    leaving    bigint[]    NOT NULL,
    coming     bigint[]    NOT NULL,
    state      text        NOT NULL DEFAULT 'PLANNED' CHECK (state IN ('PLANNED', 'COMING', 'DONE'))
);
CREATE INDEX mission_reliefs_mission ON mission_reliefs (mission_id);
CREATE INDEX mission_reliefs_user ON mission_reliefs (user_id);

-- Wann der Spieler zuletzt neue Aufträge bekam.
ALTER TABLE users ADD COLUMN plans_offered_at timestamptz;
