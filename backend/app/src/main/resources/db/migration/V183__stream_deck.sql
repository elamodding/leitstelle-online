-- Stream Deck: Ein Code aus dem Spiel verbindet das Plugin, danach meldet es sich mit einem eigenen Schlüssel an. Gespeichert ist nur dessen Prüfsumme.
CREATE TABLE deck_codes (
    user_id    bigint      PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    code       text        NOT NULL UNIQUE,
    session_version integer NOT NULL,
    expires_at timestamptz NOT NULL
);
CREATE TABLE deck_devices (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    key_hash        text        NOT NULL UNIQUE,
    name            text        NOT NULL,
    session_version integer     NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    last_used_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX deck_devices_user_ix ON deck_devices (user_id);
