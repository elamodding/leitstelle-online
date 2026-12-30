-- Wochencodes: Der Bot stellt jede Woche einen Code in einen Kanal auf Discord, im Spiel bringt er Credits.
CREATE TABLE weekly_codes (
    id         bigserial   PRIMARY KEY,
    code       text        NOT NULL UNIQUE,
    credits    bigint      NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    channel_id bigint,
    -- Fehlt, solange der Code noch nicht auf Discord steht. Bis dahin gilt er nicht.
    message_id bigint
);

CREATE TABLE weekly_code_uses (
    code_id bigint      NOT NULL REFERENCES weekly_codes ON DELETE CASCADE,
    user_id bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    used_at timestamptz NOT NULL DEFAULT now(),
    -- Nur wenn einlösen darf, wer verknüpft ist: Dann zählt auch jedes Discord-Konto je Code einmal.
    discord_id text,
    PRIMARY KEY (code_id, user_id),
    UNIQUE (code_id, discord_id)
);
CREATE INDEX weekly_code_uses_user ON weekly_code_uses (user_id);
