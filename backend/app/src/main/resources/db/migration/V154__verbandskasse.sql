-- Wofür die Verbundskasse Geld ausgeben kann: Projekte, Zuschüsse, Startpakete und Wochenziele.

-- Dauerhafte Verbesserungen für alle Mitglieder. paid ist schon für die nächste Stufe eingezahlt.
CREATE TABLE alliance_projects (
    alliance_id bigint NOT NULL REFERENCES alliances ON DELETE CASCADE,
    kind        text   NOT NULL CHECK (kind IN ('TRAINING', 'BUILD', 'STAFF', 'WORK')),
    stage       int    NOT NULL DEFAULT 0 CHECK (stage >= 0),
    paid        bigint NOT NULL DEFAULT 0 CHECK (paid >= 0),
    PRIMARY KEY (alliance_id, kind)
);

-- Zuschuss für ein bestimmtes Fahrzeug. Mit der Zusage geht das Geld aus der Kasse und wartet auf den Kauf.
CREATE TABLE alliance_grants (
    id              bigserial   PRIMARY KEY,
    alliance_id     bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id         bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    vehicle_type_id bigint      NOT NULL REFERENCES vehicle_types ON DELETE CASCADE,
    amount          bigint      NOT NULL CHECK (amount > 0),
    reason          text        NOT NULL,
    state           text        NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'APPROVED', 'USED', 'REJECTED', 'EXPIRED', 'WITHDRAWN')),
    decided_by      bigint      REFERENCES users ON DELETE SET NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    decided_at      timestamptz,
    valid_until     timestamptz
);
CREATE INDEX alliance_grants_ix ON alliance_grants (alliance_id, id DESC);
CREATE UNIQUE INDEX alliance_grants_open_ux ON alliance_grants (user_id) WHERE state IN ('OPEN', 'APPROVED');

-- Startpaket für neue Mitglieder, 0 heißt keins. Jeder bekommt es im selben Verbund nur einmal.
ALTER TABLE alliances ADD COLUMN starter_credits bigint NOT NULL DEFAULT 0 CHECK (starter_credits >= 0);
CREATE TABLE alliance_starters (
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    amount      bigint      NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (alliance_id, user_id)
);
-- Wer schon dabei ist, bekommt es auch nach einem Austritt und neuen Beitritt nicht.
INSERT INTO alliance_starters (alliance_id, user_id, amount) SELECT alliance_id, user_id, 0 FROM alliance_members;

-- Wochenziel: Die fleißigsten Mitglieder teilen sich die Prämie, sie liegt ab dem Start bereit.
CREATE TABLE alliance_goals (
    id          bigserial   PRIMARY KEY,
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint      REFERENCES users ON DELETE SET NULL,
    kind        text        NOT NULL CHECK (kind IN ('MISSIONS', 'HELP', 'TASKS')),
    minimum     int         NOT NULL CHECK (minimum > 0),
    pool        bigint      NOT NULL CHECK (pool > 0),
    places      int         NOT NULL CHECK (places > 0),
    state       text        NOT NULL DEFAULT 'RUNNING' CHECK (state IN ('RUNNING', 'DONE', 'CANCELLED')),
    starts_at   timestamptz NOT NULL,
    ends_at     timestamptz NOT NULL
);
CREATE INDEX alliance_goals_ix ON alliance_goals (alliance_id, id DESC);
CREATE UNIQUE INDEX alliance_goals_running_ux ON alliance_goals (alliance_id) WHERE state = 'RUNNING';
CREATE TABLE alliance_goal_winners (
    goal_id bigint NOT NULL REFERENCES alliance_goals ON DELETE CASCADE,
    user_id bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    place   int    NOT NULL,
    count   int    NOT NULL,
    amount  bigint NOT NULL,
    PRIMARY KEY (goal_id, user_id)
);
