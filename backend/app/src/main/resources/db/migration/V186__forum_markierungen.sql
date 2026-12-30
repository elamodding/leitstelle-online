-- Markierungen für Themen im Forum, in beide Richtungen mit den Tags der Forenkanäle abgeglichen, und die Frage, ob ein Thema geschlossen werden kann.

-- discord_tag: Kennung auf Discord, NULL, solange es die Markierung dort nicht gibt. discord_emoji: Emoji des Servers, das hat keine Schreibweise fürs Web.
-- gone: im Web gelöscht, verschwindet mit dem nächsten Abgleich auch auf Discord.
CREATE TABLE forum_tags (
    id            bigserial PRIMARY KEY,
    board_id      bigint    NOT NULL REFERENCES forum_boards ON DELETE CASCADE,
    name          text      NOT NULL,
    emoji         text      NOT NULL DEFAULT '',
    discord_emoji bigint,
    team_only     boolean   NOT NULL DEFAULT false,
    position      int       NOT NULL DEFAULT 0,
    discord_tag   bigint,
    gone          boolean   NOT NULL DEFAULT false
);
CREATE INDEX forum_tags_board_ix ON forum_tags (board_id, position, id);

CREATE TABLE forum_topic_tags (
    topic_id bigint NOT NULL REFERENCES forum_topics ON DELETE CASCADE,
    tag_id   bigint NOT NULL REFERENCES forum_tags ON DELETE CASCADE,
    PRIMARY KEY (topic_id, tag_id)
);
CREATE INDEX forum_topic_tags_tag_ix ON forum_topic_tags (tag_id);

-- tags_stale: die Liste der Markierungen muss noch nach Discord.
ALTER TABLE forum_boards ADD COLUMN tag_required boolean NOT NULL DEFAULT false;
ALTER TABLE forum_boards ADD COLUMN tags_stale boolean NOT NULL DEFAULT false;

-- marks_dirty: die Markierungen des Themas müssen noch nach Discord. marks_read: die Tags, die der Beitrag dort schon hatte, sind bekannt. Vorher darf sie nichts
-- überschreiben.
ALTER TABLE forum_topics ADD COLUMN marks_dirty boolean NOT NULL DEFAULT false;
ALTER TABLE forum_topics ADD COLUMN marks_read boolean NOT NULL DEFAULT false;

-- close_state: ASKED wartet auf den Verfasser, danach CLOSED, OPEN (noch nicht erledigt) oder WITHDRAWN. close_message ist die Nachricht mit den Knöpfen auf
-- Discord, close_shown der Stand, den sie zeigt.
ALTER TABLE forum_topics ADD COLUMN close_state text CHECK (close_state IN ('ASKED', 'CLOSED', 'OPEN', 'WITHDRAWN'));
ALTER TABLE forum_topics ADD COLUMN close_at timestamptz;
ALTER TABLE forum_topics ADD COLUMN close_asker bigint REFERENCES users ON DELETE SET NULL;
ALTER TABLE forum_topics ADD COLUMN close_message bigint;
ALTER TABLE forum_topics ADD COLUMN close_shown text;
CREATE INDEX forum_topics_close_ix ON forum_topics (id) WHERE close_state IS NOT NULL;

-- Ein Anfang für die Bereiche, die es ab Werk gibt. Das Team ändert sie, wie es will.
INSERT INTO forum_tags (board_id, name, emoji, team_only, position)
SELECT b.id, t.name, t.emoji, t.team_only, t.position FROM forum_boards b JOIN (VALUES
    ('Fragen und Hilfe', 'Einsteiger', '🔰', false, 1),
    ('Fragen und Hilfe', 'Gelöst', '✅', false, 2),
    ('Ideen und Vorschläge', 'Fahrzeuge', '🚒', false, 1),
    ('Ideen und Vorschläge', 'Einsätze', '🚨', false, 2),
    ('Ideen und Vorschläge', 'Bedienung', '🖥️', false, 3),
    ('Ideen und Vorschläge', 'Geplant', '📌', true, 4),
    ('Ideen und Vorschläge', 'Umgesetzt', '✅', true, 5),
    ('Ideen und Vorschläge', 'Nicht geplant', '🚫', true, 6),
    ('Fehler melden', 'Handy und Tablet', '📱', false, 1),
    ('Fehler melden', 'Karte', '🗺️', false, 2),
    ('Fehler melden', 'In Prüfung', '🔎', true, 3),
    ('Fehler melden', 'Behoben', '✅', true, 4),
    ('Verbünde', 'Sucht Mitglieder', '📣', false, 1),
    ('Verbünde', 'Sucht Verbund', '🙋', false, 2)
) AS t (board, name, emoji, team_only, position) ON t.board = b.name;
UPDATE forum_boards b SET tags_stale = true WHERE EXISTS (SELECT 1 FROM forum_tags t WHERE t.board_id = b.id);
