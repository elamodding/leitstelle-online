-- Creator-Codes: Ein Spieler wirbt mit seinem Code neue Spieler und bekommt Belohnungen für bestimmte Anzahlen.
-- welcome_json: Belohnung für das Eingeben, stages_json: Stufen des Creators [{"count", "reward"}].
CREATE TABLE creator_codes (
    id           bigserial   PRIMARY KEY,
    code         text        NOT NULL,
    user_id      bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    active       boolean     NOT NULL DEFAULT true,
    note         text        NOT NULL DEFAULT '',
    welcome_json jsonb       NOT NULL,
    stages_json  jsonb       NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX creator_codes_code ON creator_codes (lower(code));
CREATE INDEX creator_codes_user ON creator_codes (user_id);

-- Jeder Spieler gibt höchstens einmal einen Code ein, auch wenn es den Code später nicht mehr gibt.
-- late: nachträglich eingegeben von jemandem, der bei der Einführung schon registriert war.
CREATE TABLE creator_uses (
    user_id    bigint      PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    code_id    bigint      REFERENCES creator_codes ON DELETE SET NULL,
    late       boolean     NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX creator_uses_code ON creator_uses (code_id);

-- Erreichte Stufen. Sie zählen nur einmal, auch wenn die Anzahl danach sinkt.
CREATE TABLE creator_claims (
    code_id    bigint      NOT NULL REFERENCES creator_codes ON DELETE CASCADE,
    count      int         NOT NULL,
    reached_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (code_id, count)
);

-- Vorlage für neue Codes. Ohne Zeile gilt die des Spiels.
CREATE TABLE creator_plan (
    id           boolean PRIMARY KEY DEFAULT true CHECK (id),
    welcome_json jsonb   NOT NULL,
    stages_json  jsonb   NOT NULL
);

-- So oft hat das Spiel schon nach einem Code gefragt. Leer bei allen, die sich erst danach registrieren: Sie geben ihn gleich dabei ein.
ALTER TABLE users ADD COLUMN creator_asks int, ADD COLUMN creator_asked_at timestamptz;
UPDATE users SET creator_asks = 0;

-- Wer Booster vergeben und Credits gutschreiben darf, darf auch Creator-Codes verwalten.
INSERT INTO role_permissions (role, permission)
SELECT DISTINCT role, 'CREATORS' FROM role_permissions WHERE permission = 'BOOSTERS'
    AND role IN (SELECT role FROM role_permissions WHERE permission = 'PLAYERS_MONEY');
