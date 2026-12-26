-- Anmelden über Discord oder Google. Solche Konten haben am Anfang weder Passwort (leerer Hashwert) noch E-Mail-Adresse.
ALTER TABLE users ALTER COLUMN email DROP NOT NULL;
ALTER TABLE users ADD COLUMN email_verified_at timestamptz;
-- Credits für die erste bestätigte Adresse: OPEN = stehen noch aus, PAID = ausgezahlt, leer = gibt es für dieses Konto nicht.
ALTER TABLE users ADD COLUMN email_bonus text CHECK (email_bonus IN ('OPEN', 'PAID'));

CREATE TABLE external_logins (
    provider  text        NOT NULL CHECK (provider IN ('DISCORD', 'GOOGLE')),
    subject   text        NOT NULL,
    user_id   bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    name      text        NOT NULL,
    linked_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, subject),
    UNIQUE (user_id, provider)
);

-- Codes zum Bestätigen einer Adresse, gespeichert ist nur ihr Hashwert. Je Konto gilt der neueste.
CREATE TABLE email_confirms (
    user_id    bigint      PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    email      text        NOT NULL,
    code_hash  text        NOT NULL,
    tries      int         NOT NULL DEFAULT 0,
    expires_at timestamptz NOT NULL
);

-- Eingerichtet im Admin-Bereich.
CREATE TABLE login_settings (
    id            boolean PRIMARY KEY DEFAULT true CHECK (id),
    discord       boolean NOT NULL DEFAULT true,
    google        boolean NOT NULL DEFAULT true,
    google_id     text    NOT NULL DEFAULT '',
    google_secret text    NOT NULL DEFAULT ''
);
INSERT INTO login_settings DEFAULT VALUES;

-- Wer sich mit diesem Konto des Anbieters schon einmal registriert hat, bekommt die Credits für die Adresse nicht noch einmal.
CREATE TABLE email_bonus_subjects (
    provider text NOT NULL,
    subject  text NOT NULL,
    PRIMARY KEY (provider, subject)
);

-- Ein ersetztes Passwort sperrt alle aus, auch wer einen eigenen Anbieter verbunden hatte. Das erste Passwort eines Kontos ändert daran nichts.
CREATE FUNCTION external_logins_drop() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    DELETE FROM external_logins WHERE user_id = NEW.id;
    RETURN NULL;
END $$;
CREATE TRIGGER external_logins_drop AFTER UPDATE OF password_hash ON users FOR EACH ROW
    WHEN (OLD.password_hash <> '' AND OLD.password_hash IS DISTINCT FROM NEW.password_hash) EXECUTE FUNCTION external_logins_drop();
