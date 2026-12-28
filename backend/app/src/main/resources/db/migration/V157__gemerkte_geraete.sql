-- Browser, in denen der Admin-Bereich eine Zeit lang ohne neuen Einmalcode aufgeht. Gespeichert ist nur ein Hash des Cookies.
-- session_version: Neues Passwort, anderer Rang oder zurückgesetzter zweiter Faktor machen den Eintrag ungültig.
CREATE TABLE admin_devices (
    id              bigserial   PRIMARY KEY,
    user_id         bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    token_hash      text        NOT NULL UNIQUE,
    session_version int         NOT NULL,
    user_agent      text        NOT NULL DEFAULT '',
    ip              text        NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    last_used_at    timestamptz NOT NULL DEFAULT now(),
    expires_at      timestamptz NOT NULL
);
CREATE INDEX admin_devices_user_ix ON admin_devices (user_id);

-- Der Abgleich war aus und läuft wieder: Was auf Discord inzwischen fehlt, gilt nicht als gelöscht.
ALTER TABLE forum_boards ADD COLUMN discord_resumed boolean NOT NULL DEFAULT false;
-- Lässt sich ein Beitrag auf Discord nicht löschen, versucht es der Bot später noch einmal.
ALTER TABLE forum_gone ADD COLUMN retry_at timestamptz;
