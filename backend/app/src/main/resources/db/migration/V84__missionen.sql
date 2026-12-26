-- Missionen: Ziele für einen Tag, eine Woche oder einen Monat. Jeder Spieler bekommt seine eigene Auswahl aus dem Plan des Teams.
CREATE TABLE quest_rounds (
    user_id    bigint  NOT NULL REFERENCES users ON DELETE CASCADE,
    period     text    NOT NULL CHECK (period IN ('DAY', 'WEEK', 'MONTH')),
    starts     date    NOT NULL,
    bonus_json jsonb   NOT NULL,
    bonus_paid boolean NOT NULL DEFAULT false,
    PRIMARY KEY (user_id, period)
);
CREATE TABLE player_quests (
    id         bigserial PRIMARY KEY,
    user_id    bigint  NOT NULL,
    period     text    NOT NULL,
    metric     text    NOT NULL,
    org        text,
    target     bigint  NOT NULL CHECK (target > 0),
    progress   bigint  NOT NULL DEFAULT 0,
    quest_json jsonb   NOT NULL,
    last_day   date,
    claimed_at timestamptz,
    FOREIGN KEY (user_id, period) REFERENCES quest_rounds ON DELETE CASCADE
);
CREATE INDEX player_quests_user_ix ON player_quests (user_id, period, id);

-- Eigene Auswahl des Teams. Ohne Zeile gilt der Auslieferungszustand des Spiels.
CREATE TABLE quest_plan (
    id        boolean PRIMARY KEY DEFAULT true CHECK (id),
    plan_json jsonb   NOT NULL
);
