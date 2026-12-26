-- Was für das Team neu zu prüfen ist. Daraus entstehen die Hinweise im Admin-Bereich, im Spiel und auf Discord.
CREATE TABLE moderation_news (
    id         bigserial   PRIMARY KEY,
    kind       text        NOT NULL,
    -- Um wen es geht: der Verfasser des Packs oder der Gemeldete.
    subject_id bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    pack       text,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX moderation_news_subject ON moderation_news (subject_id);
