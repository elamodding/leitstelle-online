-- Spielkonto und Discord-Konto gehören zusammen. „level“ ist die Stufe, deren Rolle das Mitglied zuletzt bekam.
CREATE TABLE discord_links (
    user_id      bigint      PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    discord_id   bigint      NOT NULL UNIQUE,
    discord_name text        NOT NULL,
    level        text,
    linked_at    timestamptz NOT NULL DEFAULT now()
);

-- Kurzlebige Codes aus den Einstellungen des Spiels, je Konto höchstens einer.
CREATE TABLE discord_link_codes (
    user_id    bigint      PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    code       text        NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL
);

-- Kanal zu einem Ticket aus dem Spiel. „hidden“: Jemand hat den Kanal gelöscht, erst eine neue Nachricht öffnet ihn wieder.
CREATE TABLE discord_game_tickets (
    ticket_id    bigint  PRIMARY KEY REFERENCES tickets ON DELETE CASCADE,
    guild_id     bigint  NOT NULL,
    channel_id   bigint  UNIQUE,
    last_message bigint  NOT NULL DEFAULT 0,
    owner_id     bigint,
    hidden       boolean NOT NULL DEFAULT false
);

-- Nachricht auf Discord, aus der diese Antwort stammt. Der Bot wiederholt sie dort nicht.
ALTER TABLE ticket_messages ADD COLUMN discord_message bigint;
CREATE UNIQUE INDEX ticket_messages_discord_ux ON ticket_messages (discord_message) WHERE discord_message IS NOT NULL;

-- Eingriffe der automatischen Moderation und des Teams.
CREATE TABLE discord_incidents (
    id         bigserial   PRIMARY KEY,
    guild_id   bigint      NOT NULL,
    user_id    bigint      NOT NULL,
    user_name  text        NOT NULL,
    kind       text        NOT NULL CHECK (kind IN ('AUTO', 'WARN', 'MUTE', 'PURGE')),
    detail     text        NOT NULL,
    by_name    text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX discord_incidents_user_ix ON discord_incidents (guild_id, user_id, created_at DESC);

-- Dauerhafte Einladung, die das Spiel zeigt.
ALTER TABLE discord_settings ADD COLUMN invite text;

-- Auslastung des Servers für die Verläufe im Admin-Bereich.
CREATE TABLE server_samples (
    at           timestamptz PRIMARY KEY,
    cpu_percent  real,
    memory_used  bigint,
    memory_total bigint,
    heap_used    bigint      NOT NULL,
    heap_max     bigint      NOT NULL,
    disk_used    bigint      NOT NULL,
    disk_total   bigint      NOT NULL,
    database     bigint      NOT NULL
);
