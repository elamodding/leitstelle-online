-- Zugang des Discord-Bots und seine Einstellungen. Den Token gibt das Backend nie wieder aus.
CREATE TABLE discord_settings (
    id           smallint    PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    token        text        NOT NULL DEFAULT '',
    guild_id     bigint,
    options_json jsonb       NOT NULL DEFAULT '{}',
    -- Nur Neuigkeiten danach gehen an Discord.
    posts_since  timestamptz NOT NULL DEFAULT now()
);

-- Vom Bot angelegte Rollen, Kanäle und Nachrichten. So dürfen sie in Discord umbenannt werden.
CREATE TABLE discord_objects (
    guild_id   bigint NOT NULL,
    key        text   NOT NULL,
    discord_id bigint NOT NULL,
    PRIMARY KEY (guild_id, key)
);

-- Die Nachrichten selbst bleiben in Discord.
CREATE TABLE discord_tickets (
    id         bigserial   PRIMARY KEY,
    guild_id   bigint      NOT NULL,
    channel_id bigint UNIQUE,
    user_id    bigint      NOT NULL,
    user_name  text        NOT NULL,
    topic      text        NOT NULL,
    subject    text        NOT NULL,
    claimed_by text,
    created_at timestamptz NOT NULL DEFAULT now(),
    closed_at  timestamptz,
    closed_by  text
);
CREATE INDEX discord_tickets_open_ix ON discord_tickets (guild_id, user_id) WHERE closed_at IS NULL;

CREATE TABLE discord_posts (
    kind text NOT NULL,
    ref  text NOT NULL,
    PRIMARY KEY (kind, ref)
);
