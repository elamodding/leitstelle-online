-- Codes für „Passwort vergessen“. Jeder gehört zu der Anforderung, die ihn ausgelöst hat: So kann niemand mit fremdem
-- Namen den Code eines anderen ersetzen oder aufbrauchen. Gespeichert sind nur Hashwerte.
CREATE TABLE password_resets (
    request    text        PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    code_hash  text        NOT NULL,
    tries      int         NOT NULL DEFAULT 0,
    expires_at timestamptz NOT NULL
);
CREATE INDEX password_resets_user ON password_resets (user_id);

-- Neues Passwort oder neue Adresse, egal von wem: Offene Codes gelten nicht weiter.
CREATE FUNCTION password_resets_drop() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    DELETE FROM password_resets WHERE user_id = NEW.id;
    RETURN NULL;
END $$;
CREATE TRIGGER password_resets_drop AFTER UPDATE OF password_hash, email ON users FOR EACH ROW
    WHEN (OLD.password_hash IS DISTINCT FROM NEW.password_hash OR lower(OLD.email) IS DISTINCT FROM lower(NEW.email))
    EXECUTE FUNCTION password_resets_drop();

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
