-- Ein Ticket kann auf den Spieler warten und hat für das Team eine Dringlichkeit, Etiketten und ein Sammelticket.
ALTER TABLE tickets DROP CONSTRAINT tickets_state_check;
ALTER TABLE tickets
    ADD CONSTRAINT tickets_state_check CHECK (state IN ('OPEN', 'IN_PROGRESS', 'WAITING', 'DONE')),
    ADD COLUMN priority      text        NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    ADD COLUMN labels        text[]      NOT NULL DEFAULT '{}',
    ADD COLUMN parent_id     bigint      REFERENCES tickets ON DELETE SET NULL,
    -- Seit wann es auf den Spieler wartet und wann er daran erinnert wurde.
    ADD COLUMN waiting_since timestamptz,
    ADD COLUMN reminded_at   timestamptz,
    ADD COLUMN closed_at     timestamptz,
    -- Wann das Team zuletzt erinnert wurde, dass hier jemand auf Antwort wartet.
    ADD COLUMN nudged_at     timestamptz,
    ADD COLUMN rating        smallint    CHECK (rating BETWEEN 1 AND 5),
    ADD COLUMN rating_text   text,
    ADD COLUMN rated_at      timestamptz,
    -- Angaben zu Browser und Bildschirm, die der Spieler mitgeschickt hat.
    ADD COLUMN tech_json     jsonb;
UPDATE tickets SET closed_at = updated_at WHERE state = 'DONE';
CREATE INDEX tickets_parent_ix ON tickets (parent_id) WHERE parent_id IS NOT NULL;

-- SYSTEM: Hinweis des Spiels, etwa vor dem automatischen Schließen.
ALTER TABLE ticket_messages DROP CONSTRAINT ticket_messages_kind_check;
ALTER TABLE ticket_messages ADD CONSTRAINT ticket_messages_kind_check CHECK (kind IN ('PLAYER', 'STAFF', 'NOTE', 'AI', 'SYSTEM'));

-- Bilder. Ohne Nachricht sind sie nur hochgeladen und verschwinden nach einem Tag.
CREATE TABLE ticket_images (
    id          uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    message_id  bigint      REFERENCES ticket_messages ON DELETE CASCADE,
    uploader_id bigint      REFERENCES users ON DELETE SET NULL,
    media_type  text        NOT NULL,
    data        bytea       NOT NULL,
    width       int         NOT NULL,
    height      int         NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ticket_images_message_ix ON ticket_images (message_id);
CREATE INDEX ticket_images_loose_ix ON ticket_images (uploader_id, created_at) WHERE message_id IS NULL;

-- Was mit dem Ticket passiert ist, nur für das Team.
CREATE TABLE ticket_events (
    id         bigserial   PRIMARY KEY,
    ticket_id  bigint      NOT NULL REFERENCES tickets ON DELETE CASCADE,
    actor      text        NOT NULL,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ticket_events_ticket_ix ON ticket_events (ticket_id, id);

-- Antwortvorlagen mit Titel. Bisher standen sie als bloße Texte in den Einstellungen.
CREATE TABLE ticket_templates (
    id       bigserial PRIMARY KEY,
    title    text      NOT NULL,
    category text      CHECK (category IN ('QUESTION', 'BUG', 'ACCOUNT', 'PLAYER', 'IDEA')),
    text     text      NOT NULL
);
INSERT INTO ticket_templates (title, text)
SELECT CASE WHEN length(x) > 60 THEN left(x, 59) || '…' ELSE x END, x
FROM game_settings, jsonb_array_elements_text(value_json) WITH ORDINALITY e(x, i)
WHERE key = 'texts.ticketAnswers' AND jsonb_typeof(value_json) = 'array' AND x <> '' ORDER BY i;
INSERT INTO ticket_templates (title, category, text)
SELECT * FROM (VALUES
    ('Eingangsbestätigung', NULL, 'Hallo {spieler}, danke für deine Nachricht. Wir sehen uns das an und melden uns in diesem Ticket.'),
    ('Fehler: genauer beschreiben', 'BUG', 'Hallo {spieler}, kannst du uns genauer beschreiben, was du vorher gemacht hast? Ein Bildschirmfoto hilft uns sehr, du kannst es direkt hier anhängen.'),
    ('Fehler behoben', 'BUG', 'Hallo {spieler}, der Fehler ist behoben. Lade die Seite bitte einmal neu. Klappt es jetzt?'),
    ('So gewollt', 'QUESTION', 'Hallo {spieler}, das ist so gewollt. Mehr dazu steht im Spiel unter „Hilfe“ in der Anleitung.')) v(title, category, text)
WHERE NOT EXISTS (SELECT 1 FROM ticket_templates);
DELETE FROM game_settings WHERE key = 'texts.ticketAnswers';
