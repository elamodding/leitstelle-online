-- Aktivität auf Discord. Hier steht nur, wer geschrieben, gesprochen oder mitgespielt hat.
CREATE TABLE discord_members (
    discord_id    bigint      PRIMARY KEY,
    name          text        NOT NULL,
    xp            bigint      NOT NULL DEFAULT 0,
    week_xp       bigint      NOT NULL DEFAULT 0,
    -- Höchste erreichte Stufe. Sie sinkt nie, damit es jede Prämie nur einmal gibt.
    level         int         NOT NULL DEFAULT 0,
    messages      bigint      NOT NULL DEFAULT 0,
    voice_minutes bigint      NOT NULL DEFAULT 0,
    last_at       timestamptz
);
CREATE INDEX discord_members_xp_ix ON discord_members (xp DESC);

-- Sprachkanäle, die Mitglieder selbst geöffnet haben.
CREATE TABLE discord_rooms (
    channel_id bigint      PRIMARY KEY,
    guild_id   bigint      NOT NULL,
    owner_id   bigint      NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE discord_quiz (
    id           bigserial   PRIMARY KEY,
    channel_id   bigint      NOT NULL,
    message_id   bigint,
    question     text        NOT NULL,
    answers_json jsonb       NOT NULL,
    correct      int         NOT NULL,
    posted_at    timestamptz NOT NULL DEFAULT now(),
    closed_at    timestamptz
);
CREATE TABLE discord_quiz_answers (
    quiz_id    bigint NOT NULL REFERENCES discord_quiz ON DELETE CASCADE,
    discord_id bigint NOT NULL,
    name       text   NOT NULL,
    choice     int    NOT NULL,
    PRIMARY KEY (quiz_id, discord_id)
);

-- Blitzalarm: Wer zuerst drückt, übernimmt.
CREATE TABLE discord_alarms (
    id         bigserial   PRIMARY KEY,
    channel_id bigint      NOT NULL,
    message_id bigint,
    text       text        NOT NULL,
    posted_at  timestamptz NOT NULL DEFAULT now(),
    closed_at  timestamptz,
    winner_id  bigint
);

CREATE TABLE discord_giveaways (
    id           bigserial   PRIMARY KEY,
    channel_id   bigint      NOT NULL,
    message_id   bigint,
    title        text        NOT NULL,
    text         text        NOT NULL,
    credits      bigint      NOT NULL DEFAULT 0 CHECK (credits >= 0),
    -- Zusätzlicher Booster, sonst leer
    booster_json jsonb,
    winners      int         NOT NULL CHECK (winners BETWEEN 1 AND 50),
    created_by   text        NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    ends_at      timestamptz NOT NULL,
    ended_at     timestamptz,
    cancelled    boolean     NOT NULL DEFAULT false
);
CREATE TABLE discord_giveaway_entries (
    giveaway_id bigint  NOT NULL REFERENCES discord_giveaways ON DELETE CASCADE,
    discord_id  bigint  NOT NULL,
    name        text    NOT NULL,
    won         boolean NOT NULL DEFAULT false,
    PRIMARY KEY (giveaway_id, discord_id)
);
