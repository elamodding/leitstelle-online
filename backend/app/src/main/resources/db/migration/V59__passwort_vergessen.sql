-- Codes für „Passwort vergessen“. Je Konto gilt nur der neueste, gespeichert ist nur sein Hashwert.
CREATE TABLE password_resets (
    user_id    bigint      PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    code_hash  text        NOT NULL,
    tries      int         NOT NULL DEFAULT 0,
    expires_at timestamptz NOT NULL
);

-- Postausgang des Servers, eingerichtet im Admin-Bereich. Ohne Zeile verschickt das Spiel keine E-Mails.
CREATE TABLE mail_settings (
    id         boolean PRIMARY KEY DEFAULT true CHECK (id),
    host       text        NOT NULL,
    port       int         NOT NULL,
    security   text        NOT NULL CHECK (security IN ('TLS', 'STARTTLS', 'NONE')),
    username   text        NOT NULL,
    password   text        NOT NULL,
    sender     text        NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE login_log DROP CONSTRAINT login_log_kind_check;
ALTER TABLE login_log ADD CONSTRAINT login_log_kind_check CHECK (kind IN ('REGISTER', 'LOGIN', 'FAILED', 'ADMIN', 'RESET'));
