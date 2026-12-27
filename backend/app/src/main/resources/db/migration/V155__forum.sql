-- Öffentliches Forum unter eigener Adresse, in beide Richtungen mit Forenkanälen auf Discord abgeglichen.

-- discord_channel gehört zum Bereich, solange synced gilt. Ohne Kanal legt der Bot einen an.
-- discord_own: der Bot hat ihn angelegt und hält Name, Thema und Rechte aktuell. discord_stale: das steht noch aus.
CREATE TABLE forum_boards (
    id              bigserial   PRIMARY KEY,
    name            text        NOT NULL,
    description     text        NOT NULL DEFAULT '',
    position        int         NOT NULL DEFAULT 0,
    team_only       boolean     NOT NULL DEFAULT false,
    synced          boolean     NOT NULL DEFAULT true,
    discord_channel bigint      UNIQUE,
    discord_error   text,
    discord_own     boolean     NOT NULL DEFAULT false,
    discord_stale   boolean     NOT NULL DEFAULT false,
    created_at      timestamptz NOT NULL DEFAULT now()
);

-- Verfasser ist ein Spieler (user_id) oder jemand auf Discord ohne Spielkonto (discord_user, discord_name).
-- discord_read: bis zu dieser Nachricht ist der Beitrag auf Discord gelesen. dirty: Titel oder Sperre müssen noch nach Discord.
CREATE TABLE forum_topics (
    id             bigserial   PRIMARY KEY,
    board_id       bigint      NOT NULL REFERENCES forum_boards ON DELETE CASCADE,
    user_id        bigint      REFERENCES users ON DELETE SET NULL,
    discord_user   bigint,
    discord_name   text,
    title          text        NOT NULL,
    pinned         boolean     NOT NULL DEFAULT false,
    closed         boolean     NOT NULL DEFAULT false,
    created_at     timestamptz NOT NULL DEFAULT now(),
    last_at        timestamptz NOT NULL DEFAULT now(),
    changed_at     timestamptz NOT NULL DEFAULT now(),
    deleted_at     timestamptz,
    discord_thread bigint      UNIQUE,
    discord_read   bigint      NOT NULL DEFAULT 0,
    discord_retry  timestamptz,
    dirty          boolean     NOT NULL DEFAULT false
);
CREATE INDEX forum_topics_board_ix ON forum_topics (board_id, pinned DESC, last_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX forum_topics_last_ix ON forum_topics (last_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX forum_topics_changed_ix ON forum_topics (changed_at);

-- opening ist der erste Beitrag, mit dem das Thema beginnt. Auf Discord hat er dieselbe Kennung wie der Thread.
CREATE TABLE forum_posts (
    id              bigserial   PRIMARY KEY,
    topic_id        bigint      NOT NULL REFERENCES forum_topics ON DELETE CASCADE,
    user_id         bigint      REFERENCES users ON DELETE SET NULL,
    discord_user    bigint,
    discord_name    text,
    from_discord    boolean     NOT NULL DEFAULT false,
    opening         boolean     NOT NULL DEFAULT false,
    text            text        NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    edited_at       timestamptz,
    deleted_at      timestamptz,
    discord_message bigint      UNIQUE,
    dirty           boolean     NOT NULL DEFAULT false
);
CREATE INDEX forum_posts_topic_ix ON forum_posts (topic_id, id);
CREATE INDEX forum_posts_user_ix ON forum_posts (user_id);
CREATE INDEX forum_posts_search_ix ON forum_posts USING gin (to_tsvector('german', text)) WHERE deleted_at IS NULL;
CREATE INDEX forum_topics_search_ix ON forum_topics USING gin (to_tsvector('german', title)) WHERE deleted_at IS NULL;

-- Bis zu welchem Beitrag jemand ein Thema gelesen hat, und wer bei Antworten Post bekommt.
CREATE TABLE forum_reads (
    user_id  bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    topic_id bigint NOT NULL REFERENCES forum_topics ON DELETE CASCADE,
    post_id  bigint NOT NULL,
    PRIMARY KEY (user_id, topic_id)
);
-- told: seit dem letzten Lesen schon benachrichtigt.
CREATE TABLE forum_follows (
    user_id  bigint  NOT NULL REFERENCES users ON DELETE CASCADE,
    topic_id bigint  NOT NULL REFERENCES forum_topics ON DELETE CASCADE,
    told     boolean NOT NULL DEFAULT false,
    PRIMARY KEY (user_id, topic_id)
);
CREATE INDEX forum_follows_topic_ix ON forum_follows (topic_id);
-- Alles vor diesem Zeitpunkt gilt als gelesen.
ALTER TABLE users ADD COLUMN forum_read_at timestamptz;

CREATE TABLE forum_reports (
    post_id     bigint      NOT NULL REFERENCES forum_posts ON DELETE CASCADE,
    user_id     bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    reason      text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    resolved_at timestamptz,
    resolution  text,
    PRIMARY KEY (post_id, user_id)
);
CREATE INDEX forum_reports_open_ix ON forum_reports (post_id) WHERE resolved_at IS NULL;

INSERT INTO forum_boards (name, description, position, team_only) VALUES
    ('Ankündigungen', 'Neues vom Team. Antworten darf jeder.', 1, true),
    ('Allgemeines', 'Alles rund um Leitstelle-Live.', 2, false),
    ('Fragen und Hilfe', 'Du kommst nicht weiter? Hier helfen dir andere Spieler.', 3, false),
    ('Ideen und Vorschläge', 'Was fehlt dir im Spiel?', 4, false),
    ('Fehler melden', 'Etwas funktioniert nicht? Beschreibe, was du getan hast und was passiert ist.', 5, false),
    ('Verbünde', 'Verbünde stellen sich vor und suchen Mitglieder.', 6, false),
    ('Leitstellen und Wachen', 'Zeig, was du gebaut hast, und tausch dich über Aufbau und AAO aus.', 7, false),
    ('Plauderecke', 'Alles, was nichts mit dem Spiel zu tun hat.', 8, false);

-- Beiträge, die auf Discord noch verschwinden müssen, weil ihr Thema den Bereich gewechselt hat.
CREATE TABLE forum_gone (
    thread_id bigint PRIMARY KEY
);
