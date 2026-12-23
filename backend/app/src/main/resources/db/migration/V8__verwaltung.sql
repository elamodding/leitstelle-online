-- Zweiter Teil der Verwaltung: Events, Moderation, Kommunikation, Tickets, Sicherheit, Icons, Funkrufnamen.

INSERT INTO role_permissions (role, permission) VALUES
    ('ADMIN', 'ECONOMY'), ('ADMIN', 'EVENTS'), ('ADMIN', 'MODERATION'), ('ADMIN', 'COMMUNICATION'),
    ('ADMIN', 'TICKETS'), ('ADMIN', 'SECURITY'),
    ('MODERATOR', 'MODERATION'), ('SUPPORT', 'TICKETS');

-- Events: Bonus auf Credits, Rabatt, mehr Einsätze, eigene Vorlagen und eine Belohnung.
CREATE TABLE events (
    id                bigserial PRIMARY KEY,
    name              text        NOT NULL,
    description       text        NOT NULL DEFAULT '',
    theme             text        NOT NULL DEFAULT 'NONE',
    start_at          timestamptz NOT NULL,
    end_at            timestamptz NOT NULL,
    credits_percent   int         NOT NULL DEFAULT 0 CHECK (credits_percent BETWEEN 0 AND 500),
    discount_percent  int         NOT NULL DEFAULT 0 CHECK (discount_percent BETWEEN 0 AND 90),
    rate_percent      int         NOT NULL DEFAULT 0 CHECK (rate_percent BETWEEN 0 AND 400),
    -- Schlüssel von Einsatzvorlagen, die während des Events häufiger oder überhaupt erst vorkommen.
    templates_json    jsonb       NOT NULL DEFAULT '[]',
    template_factor   int         NOT NULL DEFAULT 3 CHECK (template_factor BETWEEN 1 AND 50),
    -- Vieleck als Liste von Punkten. Vorlagen und Einsatzrate gelten dann nur bei Wachen darin.
    area_json         jsonb,
    goal              int         NOT NULL DEFAULT 0 CHECK (goal >= 0),
    reward_credits    bigint      NOT NULL DEFAULT 0 CHECK (reward_credits >= 0),
    created_at        timestamptz NOT NULL DEFAULT now(),
    CHECK (end_at > start_at)
);
CREATE INDEX events_time_ix ON events (end_at);
CREATE TABLE event_progress (
    event_id   bigint      NOT NULL REFERENCES events ON DELETE CASCADE,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    missions   int         NOT NULL DEFAULT 0,
    claimed_at timestamptz,
    PRIMARY KEY (event_id, user_id)
);
CREATE INDEX event_progress_user_ix ON event_progress (user_id);

-- Moderation
CREATE TABLE warnings (
    id         bigserial PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    admin_id   bigint      REFERENCES users ON DELETE SET NULL,
    admin_name text        NOT NULL,
    reason     text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX warnings_user_ix ON warnings (user_id, id DESC);
ALTER TABLE chat_reports ADD COLUMN resolved_at timestamptz;
ALTER TABLE chat_reports ADD COLUMN resolution text;
CREATE INDEX chat_reports_open_ix ON chat_reports (message_id) WHERE resolved_at IS NULL;
CREATE INDEX chat_messages_user_ix ON chat_messages (user_id, id DESC);
CREATE TABLE profile_reports (
    id          bigserial PRIMARY KEY,
    user_id     bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    reporter_id bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    reason      text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    resolved_at timestamptz,
    resolution  text
);
-- Eine offene Meldung je Spieler und Ziel genügt.
CREATE UNIQUE INDEX profile_reports_open_uq ON profile_reports (user_id, reporter_id) WHERE resolved_at IS NULL;

-- Kommunikation
CREATE TABLE announcements (
    id           bigserial PRIMARY KEY,
    text         text        NOT NULL,
    level        text        NOT NULL CHECK (level IN ('INFO', 'WARNING')),
    audience     text        NOT NULL CHECK (audience IN ('ALL', 'ALLIANCE', 'LEVEL')),
    alliance_id  bigint      REFERENCES alliances ON DELETE CASCADE,
    player_level text        CHECK (player_level IN ('BEGINNER', 'ADVANCED', 'EXPERT')),
    start_at     timestamptz NOT NULL,
    end_at       timestamptz NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    CHECK (end_at > start_at),
    CHECK (audience <> 'ALLIANCE' OR alliance_id IS NOT NULL),
    CHECK (audience <> 'LEVEL' OR player_level IS NOT NULL)
);
CREATE INDEX announcements_time_ix ON announcements (end_at);
CREATE TABLE news (
    id           bigserial PRIMARY KEY,
    title        text        NOT NULL,
    text         text        NOT NULL,
    author       text        NOT NULL,
    -- Leer = Entwurf
    published_at timestamptz,
    updated_at   timestamptz NOT NULL DEFAULT now()
);

-- Support-Tickets
CREATE TABLE tickets (
    id            bigserial PRIMARY KEY,
    user_id       bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    subject       text        NOT NULL,
    category      text        NOT NULL CHECK (category IN ('QUESTION', 'BUG', 'ACCOUNT', 'PLAYER', 'IDEA')),
    state         text        NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'IN_PROGRESS', 'DONE')),
    assignee_id   bigint      REFERENCES users ON DELETE SET NULL,
    -- Es gibt eine Antwort, die der Spieler noch nicht gesehen hat.
    player_unread boolean     NOT NULL DEFAULT false,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX tickets_user_ix ON tickets (user_id, id DESC);
CREATE INDEX tickets_state_ix ON tickets (state, updated_at DESC);
CREATE TABLE ticket_messages (
    id         bigserial PRIMARY KEY,
    ticket_id  bigint      NOT NULL REFERENCES tickets ON DELETE CASCADE,
    author_id  bigint      REFERENCES users ON DELETE SET NULL,
    author     text        NOT NULL,
    -- PLAYER, STAFF (Antwort) oder NOTE (interne Notiz, sieht nur das Team)
    kind       text        NOT NULL CHECK (kind IN ('PLAYER', 'STAFF', 'NOTE')),
    text       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ticket_messages_ticket_ix ON ticket_messages (ticket_id, id);

-- Sicherheit. Fehlversuche mit unbekanntem Namen haben kein Konto.
ALTER TABLE login_log ALTER COLUMN user_id DROP NOT NULL;
-- Anschluss zu einer Adresse. Bei IPv6 gehört einem Anschluss das ganze /64, die Adressen darin wechseln.
CREATE FUNCTION network_of(ip text) RETURNS text LANGUAGE sql IMMUTABLE PARALLEL SAFE AS $$
    SELECT CASE WHEN strpos(ip, ':') > 0 THEN network(set_masklen(split_part(ip, '%', 1)::inet, 64))::text ELSE ip END
$$;
CREATE INDEX login_log_network_ix ON login_log (network_of(ip));
CREATE INDEX login_log_kind_ix ON login_log (kind, id DESC);
CREATE TABLE ip_blocks (
    id         bigserial PRIMARY KEY,
    network    text        NOT NULL UNIQUE,
    reason     text        NOT NULL,
    until_at   timestamptz,
    created_by text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- Hochgeladene Symbole, immer als neu berechnetes PNG.
CREATE TABLE icons (
    id         bigserial PRIMARY KEY,
    name       text        NOT NULL,
    png        bytea       NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- Funkrufnamen je Bundesland. patterns_json: Muster je Organisation.
CREATE TABLE callsign_schemes (
    key           text PRIMARY KEY,
    name          text  NOT NULL,
    patterns_json jsonb NOT NULL
);

-- Für die Auswertung der Einnahmen.
CREATE INDEX transactions_mission_ix ON transactions (created_at) WHERE ref_type = 'mission';
