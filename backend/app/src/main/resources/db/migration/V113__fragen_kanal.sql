-- Fragen an die KI auf Discord mit ihren Antworten, damit das Team Lücken findet. Nach 90 Tagen gelöscht.
CREATE TABLE discord_questions (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    discord_id bigint      NOT NULL,
    name       text        NOT NULL,
    question   text        NOT NULL,
    -- leer, solange die KI schreibt oder wenn sie nicht geantwortet hat
    answer     text,
    sure       boolean,
    helpful    boolean,
    -- zählt für die Grenzen je Stunde und Tag, bei Störungen der KI nicht
    counts     boolean     NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX discord_questions_created ON discord_questions (created_at);
CREATE INDEX discord_questions_member ON discord_questions (discord_id, created_at);
