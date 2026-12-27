-- Verbund: Termine, Umfragen und Forum
CREATE TABLE alliance_dates (
    id          bigserial   PRIMARY KEY,
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint      REFERENCES users ON DELETE SET NULL,
    title       text        NOT NULL,
    text        text        NOT NULL,
    starts_at   timestamptz NOT NULL,
    minutes     integer     NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX alliance_dates_alliance ON alliance_dates (alliance_id, starts_at);

CREATE TABLE alliance_date_answers (
    date_id bigint NOT NULL REFERENCES alliance_dates ON DELETE CASCADE,
    user_id bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    answer  text   NOT NULL CHECK (answer IN ('YES', 'MAYBE', 'NO')),
    PRIMARY KEY (date_id, user_id)
);
CREATE INDEX alliance_date_answers_user ON alliance_date_answers (user_id);

CREATE TABLE alliance_polls (
    id          bigserial   PRIMARY KEY,
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint      REFERENCES users ON DELETE SET NULL,
    question    text        NOT NULL,
    options     text[]      NOT NULL,
    multiple    boolean     NOT NULL,
    ends_at     timestamptz NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX alliance_polls_alliance ON alliance_polls (alliance_id, ends_at);

CREATE TABLE alliance_poll_votes (
    poll_id  bigint   NOT NULL REFERENCES alliance_polls ON DELETE CASCADE,
    user_id  bigint   NOT NULL REFERENCES users ON DELETE CASCADE,
    -- Stelle in options, ab 0
    choice   smallint NOT NULL,
    PRIMARY KEY (poll_id, user_id, choice)
);
CREATE INDEX alliance_poll_votes_user ON alliance_poll_votes (user_id);

CREATE TABLE alliance_topics (
    id          bigserial   PRIMARY KEY,
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint      REFERENCES users ON DELETE SET NULL,
    title       text        NOT NULL,
    pinned      boolean     NOT NULL DEFAULT false,
    closed      boolean     NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now(),
    posted_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX alliance_topics_alliance ON alliance_topics (alliance_id, posted_at);

CREATE TABLE alliance_posts (
    id         bigserial   PRIMARY KEY,
    topic_id   bigint      NOT NULL REFERENCES alliance_topics ON DELETE CASCADE,
    user_id    bigint      REFERENCES users ON DELETE SET NULL,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    edited_at  timestamptz
);
CREATE INDEX alliance_posts_topic ON alliance_posts (topic_id, id);

CREATE TABLE alliance_topic_reads (
    topic_id bigint      NOT NULL REFERENCES alliance_topics ON DELETE CASCADE,
    user_id  bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    read_at  timestamptz NOT NULL,
    PRIMARY KEY (topic_id, user_id)
);
CREATE INDEX alliance_topic_reads_user ON alliance_topic_reads (user_id);

-- Wer Mitteilungen schreiben darf, darf auch planen.
UPDATE alliance_ranks SET rights = array_append(rights, 'BOARD') WHERE 'NOTICE' = ANY (rights) AND NOT 'BOARD' = ANY (rights);

-- Auszeichnungen. Welche es gibt, steht in medal_plan, ohne Zeile gilt der Auslieferungszustand.
CREATE TABLE medal_plan (
    id        boolean PRIMARY KEY DEFAULT true CHECK (id),
    plan_json jsonb NOT NULL
);
CREATE TABLE user_medals (
    user_id   bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    medal     text        NOT NULL,
    earned_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, medal)
);

-- Freundesliste. Ohne accepted_at ist es noch eine Anfrage.
CREATE TABLE friendships (
    from_id     bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    to_id       bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    created_at  timestamptz NOT NULL DEFAULT now(),
    accepted_at timestamptz,
    PRIMARY KEY (from_id, to_id),
    CHECK (from_id <> to_id)
);
CREATE UNIQUE INDEX friendships_pair ON friendships (least(from_id, to_id), greatest(from_id, to_id));
CREATE INDEX friendships_to ON friendships (to_id);
