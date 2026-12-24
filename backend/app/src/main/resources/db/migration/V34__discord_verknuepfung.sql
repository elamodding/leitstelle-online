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

-- Was auf Discord noch wegmuss, wenn Ticket oder Verknüpfung im Spiel schon weg sind: ein Kanal oder die Rollen eines Mitglieds.
-- Die Auslöser greifen auch, wenn ein ganzes Konto gelöscht wird.
CREATE TABLE discord_leftovers (
    kind       text   NOT NULL CHECK (kind IN ('CHANNEL', 'MEMBER')),
    discord_id bigint NOT NULL,
    guild_id   bigint,
    PRIMARY KEY (kind, discord_id)
);
CREATE FUNCTION discord_ticket_gone() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO discord_leftovers (kind, discord_id, guild_id) VALUES ('CHANNEL', OLD.channel_id, OLD.guild_id) ON CONFLICT DO NOTHING;
    RETURN NULL;
END $$;
CREATE TRIGGER discord_ticket_gone AFTER DELETE ON discord_game_tickets
    FOR EACH ROW WHEN (OLD.channel_id IS NOT NULL) EXECUTE FUNCTION discord_ticket_gone();
CREATE FUNCTION discord_link_gone() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO discord_leftovers (kind, discord_id) VALUES ('MEMBER', OLD.discord_id) ON CONFLICT DO NOTHING;
    RETURN NULL;
END $$;
CREATE TRIGGER discord_link_gone AFTER DELETE ON discord_links FOR EACH ROW EXECUTE FUNCTION discord_link_gone();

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
