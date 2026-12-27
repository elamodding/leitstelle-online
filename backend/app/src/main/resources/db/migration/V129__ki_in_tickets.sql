-- Bis das Team ein Ticket übernimmt, antwortet die KI. Ihre Nachrichten haben eine eigene Art.
ALTER TABLE ticket_messages DROP CONSTRAINT ticket_messages_kind_check;
ALTER TABLE ticket_messages ADD CONSTRAINT ticket_messages_kind_check CHECK (kind IN ('PLAYER', 'STAFF', 'NOTE', 'AI'));

-- ai_seen: bis zu dieser Nachricht hat die KI alles gelesen. ai_off: Der Spieler möchte lieber mit dem Team sprechen.
ALTER TABLE tickets
    ADD COLUMN ai_seen bigint  NOT NULL DEFAULT 0,
    ADD COLUMN ai_off  boolean NOT NULL DEFAULT false;
-- In Tickets von vor dem Update redet sie nicht dazwischen.
UPDATE tickets SET ai_off = true;

-- Tickets, die es nur auf Discord gibt.
ALTER TABLE discord_tickets
    ADD COLUMN ai_answers int     NOT NULL DEFAULT 0,
    ADD COLUMN ai_off     boolean NOT NULL DEFAULT false;
UPDATE discord_tickets SET ai_off = true;
