-- Eigener Bereich je Verbund auf dem Discord-Server. Ohne Fremdschlüssel auf alliances: Löst sich ein Verbund auf, räumt der Bot danach auf.
CREATE TABLE discord_alliances (
    alliance_id bigint      PRIMARY KEY,
    guild_id    bigint      NOT NULL,
    -- Ältere Nachrichten aus dem Spiel holt der Bot nicht nach.
    first_chat  bigint      NOT NULL DEFAULT 0,
    -- Bis hierhin hat der Bot den Chat auf Discord gelesen.
    last_read   bigint      NOT NULL DEFAULT 0,
    -- Seitdem trägt niemand die Rolle.
    empty_since timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now()
);

-- Rolle, Kanäle und Nachrichten eines Bereichs. shown ist ein Fingerabdruck des Inhalts.
CREATE TABLE discord_alliance_parts (
    alliance_id bigint      NOT NULL REFERENCES discord_alliances ON DELETE CASCADE,
    key         text        NOT NULL,
    discord_id  bigint      NOT NULL,
    shown       text        NOT NULL DEFAULT '',
    changed_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (alliance_id, key)
);
CREATE INDEX discord_alliance_parts_id_ix ON discord_alliance_parts (discord_id);

-- Wer die Rolle seines Verbunds trägt. present ist falsch, solange jemand nicht auf dem Server ist.
CREATE TABLE discord_alliance_members (
    discord_id  bigint  PRIMARY KEY,
    alliance_id bigint  NOT NULL REFERENCES discord_alliances ON DELETE CASCADE,
    present     boolean NOT NULL,
    -- falsch: beim nächsten Abgleich auf Discord nachsehen, ob present und Rolle noch stimmen
    checked     boolean NOT NULL DEFAULT true
);
CREATE INDEX discord_alliance_members_ix ON discord_alliance_members (alliance_id);

-- Dieselbe Nachricht auf Discord, egal wo sie geschrieben wurde.
ALTER TABLE chat_messages ADD COLUMN discord_message bigint, ADD COLUMN from_discord boolean NOT NULL DEFAULT false;
CREATE UNIQUE INDEX chat_messages_discord_ux ON chat_messages (discord_message) WHERE discord_message IS NOT NULL;
