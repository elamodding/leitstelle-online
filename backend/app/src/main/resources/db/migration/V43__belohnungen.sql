-- Das THW wählt je Fahrzeug zwischen E-Horn und Presslufthorn. Große Fahrzeuge klangen bisher schon nach Pressluft, sie behalten sie.
ALTER TABLE vehicles ADD COLUMN air_horn boolean NOT NULL DEFAULT false;
UPDATE vehicles v SET air_horn = true FROM vehicle_types t
WHERE t.id = v.type_id AND t.org = 'thw' AND (t.icon IN ('truck', 'ladder', 'crane', 'swap') OR t.icon LIKE 'img:%');

-- Ohne starts_at liegt der Booster noch im Bestand. Ein Verbandsbooster wirkt für den Verbund, in dem er eingesetzt wurde.
CREATE TABLE boosters (
    id          bigserial PRIMARY KEY,
    user_id     bigint           NOT NULL REFERENCES users ON DELETE CASCADE,
    kind        text             NOT NULL CHECK (kind IN ('SPEED', 'WORK', 'CREDITS', 'BUILD', 'TRAINING')),
    scope       text             NOT NULL CHECK (scope IN ('PLAYER', 'ALLIANCE')),
    factor      double precision NOT NULL CHECK (factor > 1),
    minutes     int              NOT NULL CHECK (minutes > 0),
    source      text             NOT NULL,
    created_at  timestamptz      NOT NULL DEFAULT now(),
    alliance_id bigint REFERENCES alliances ON DELETE SET NULL,
    starts_at   timestamptz,
    ends_at     timestamptz
);
CREATE INDEX boosters_user ON boosters (user_id) WHERE starts_at IS NULL;
CREATE INDEX boosters_end ON boosters (ends_at) WHERE ends_at IS NOT NULL;

-- Tage nach deutscher Zeit
CREATE TABLE daily_rewards (
    user_id  bigint PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    streak   int  NOT NULL,
    last_day date NOT NULL
);

CREATE TABLE special_rewards (
    id            bigserial PRIMARY KEY,
    title         text        NOT NULL,
    text          text        NOT NULL DEFAULT '',
    start_at      timestamptz NOT NULL,
    end_at        timestamptz NOT NULL CHECK (end_at > start_at),
    credits       bigint      NOT NULL DEFAULT 0 CHECK (credits >= 0),
    boosters_json jsonb       NOT NULL DEFAULT '[]'
);
CREATE TABLE special_reward_claims (
    reward_id  bigint      NOT NULL REFERENCES special_rewards ON DELETE CASCADE,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    claimed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (reward_id, user_id)
);
CREATE INDEX special_reward_claims_user ON special_reward_claims (user_id);

INSERT INTO special_rewards (title, text, start_at, end_at, credits, boosters_json) VALUES
    ('Silvester 2027', 'Frohes neues Jahr! Danke, dass du in der Silvesternacht Dienst hast.',
     '2027-01-01 00:00 Europe/Berlin', '2027-01-01 12:00 Europe/Berlin', 100000,
     '[{"kind": "CREDITS", "scope": "PLAYER", "factor": 2, "minutes": 120},
       {"kind": "SPEED", "scope": "PLAYER", "factor": 2, "minutes": 120},
       {"kind": "WORK", "scope": "ALLIANCE", "factor": 2, "minutes": 120}]');

-- Wer Credits verteilen oder Events planen darf, darf auch Booster vergeben.
INSERT INTO role_permissions (role, permission)
SELECT DISTINCT role, 'BOOSTERS' FROM role_permissions WHERE permission IN ('PLAYERS_MONEY', 'EVENTS');
