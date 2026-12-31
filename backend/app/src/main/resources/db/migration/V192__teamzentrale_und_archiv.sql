-- Teamzentrale auf Discord: Aufgaben und Abwesenheiten.
CREATE TABLE discord_tasks (
    id          bigserial PRIMARY KEY,
    guild_id    bigint      NOT NULL,
    title       text        NOT NULL,
    details     text        NOT NULL DEFAULT '',
    due         date,
    author_id   bigint      NOT NULL,
    author      text        NOT NULL,
    assignee_id bigint,
    assignee    text,
    channel_id  bigint,
    message_id  bigint,
    reminded_on date,
    created_at  timestamptz NOT NULL DEFAULT now(),
    done_at     timestamptz
);

-- Je Mitglied des Teams höchstens eine Abwesenheit.
CREATE TABLE discord_absences (
    id         bigserial PRIMARY KEY,
    guild_id   bigint NOT NULL,
    member_id  bigint NOT NULL,
    name       text   NOT NULL,
    from_day   date   NOT NULL,
    until_day  date   NOT NULL,
    reason     text   NOT NULL DEFAULT '',
    channel_id bigint,
    message_id bigint,
    UNIQUE (guild_id, member_id)
);

-- Was von gelöschten Einsätzen und Buchungen bleibt: nur Zahlen, damit Laufbahn und Auszeichnungen weiter stimmen.
-- done zählt eigene Einsätze, own davon die ohne Disponenten, siehe Archive.
CREATE TABLE archived_days (
    user_id bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    day     date   NOT NULL,
    org     text   NOT NULL,
    done    bigint NOT NULL,
    own     bigint NOT NULL,
    PRIMARY KEY (user_id, day, org)
);
CREATE TABLE archived_keywords (
    user_id  bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    org      text   NOT NULL,
    keyword  text   NOT NULL,
    n        bigint NOT NULL,
    shared   bigint NOT NULL,
    calls    bigint NOT NULL,
    guards   bigint NOT NULL,
    chases   bigint NOT NULL,
    nights   bigint NOT NULL,
    weekends bigint NOT NULL,
    holidays bigint NOT NULL,
    PRIMARY KEY (user_id, org, keyword)
);
CREATE TABLE archived_players (
    user_id   bigint PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    finished  bigint NOT NULL DEFAULT 0,
    expired   bigint NOT NULL DEFAULT 0,
    helped    bigint NOT NULL DEFAULT 0,
    majors    bigint NOT NULL DEFAULT 0,
    events    bigint NOT NULL DEFAULT 0,
    patients  bigint NOT NULL DEFAULT 0,
    prisoners bigint NOT NULL DEFAULT 0
);
CREATE TABLE archived_income (
    user_id bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    day     date   NOT NULL,
    credits bigint NOT NULL,
    quests  bigint NOT NULL,
    PRIMARY KEY (user_id, day)
);
CREATE TABLE archived_alliances (
    alliance_id bigint PRIMARY KEY REFERENCES alliances ON DELETE CASCADE,
    missions    bigint NOT NULL,
    majors      bigint NOT NULL
);
ALTER TABLE alliance_events
    ADD COLUMN archived_missions bigint NOT NULL DEFAULT 0,
    ADD COLUMN archived_done     bigint NOT NULL DEFAULT 0,
    ADD COLUMN archived_credits  bigint NOT NULL DEFAULT 0;

-- Beim Löschen eines Einsatzes sucht die Datenbank hier nach Verweisen.
CREATE INDEX chat_messages_mission_ix ON chat_messages (mission_id) WHERE mission_id IS NOT NULL;
CREATE INDEX deployment_items_mission_ix ON deployment_items (mission_id) WHERE mission_id IS NOT NULL;
CREATE INDEX alliance_transactions_created_ix ON alliance_transactions (created_at);
