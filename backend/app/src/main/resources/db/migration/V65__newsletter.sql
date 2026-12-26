-- Beim Zurückholen dieser Credits darf ein Konto ins Minus rutschen. Alles andere prüft EconomyService.
ALTER TABLE users DROP CONSTRAINT users_credits_check;

-- Newsletter: wer ihn bekommt. Nach dem Abbestellen bleibt die Zeile, damit der Link in alten E-Mails weiter gilt.
CREATE TABLE newsletter_subscribers (
    user_id    bigint      PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    token      text        NOT NULL UNIQUE,
    active     boolean     NOT NULL,
    -- Seit wann, als Nachweis der Einwilligung.
    since      timestamptz NOT NULL DEFAULT now(),
    -- Die Credits gibt es je Konto nur einmal, auch nach Abbestellen und erneutem Abonnieren.
    rewarded   boolean     NOT NULL DEFAULT false,
    -- Wie viele es waren und bis wann man sie beim Abbestellen zurückgibt. Danach steht hier 0.
    paid       bigint      NOT NULL DEFAULT 0,
    keep_until timestamptz
);

-- source: Anlass, zum Beispiel "event:12". Jeder Anlass geht nur einmal hinaus. Leer bei Newslettern des Teams.
CREATE TABLE newsletters (
    id         bigserial   PRIMARY KEY,
    topic      text        NOT NULL CHECK (topic IN ('UPDATES', 'EVENTS', 'NEWS')),
    source     text        UNIQUE,
    subject    text        NOT NULL,
    text       text        NOT NULL,
    author     text,
    created_at timestamptz NOT NULL DEFAULT now(),
    -- Was bis dahin nicht verschickt ist, bleibt liegen.
    expires_at timestamptz NOT NULL
);

CREATE TABLE newsletter_deliveries (
    newsletter_id bigint      NOT NULL REFERENCES newsletters ON DELETE CASCADE,
    user_id       bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    state         text        NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'SENT', 'FAILED')),
    tries         int         NOT NULL DEFAULT 0,
    next_at       timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (newsletter_id, user_id)
);
CREATE INDEX newsletter_deliveries_open ON newsletter_deliveries (next_at) WHERE state = 'OPEN';
CREATE INDEX newsletter_deliveries_user ON newsletter_deliveries (user_id);

-- version: bis zu dieser Version kennen die Abonnenten die Änderungen. imprint: Angaben zum Betreiber unter jedem Newsletter.
CREATE TABLE newsletter_state (
    id      boolean PRIMARY KEY DEFAULT true CHECK (id),
    version text,
    imprint text NOT NULL DEFAULT ''
);
INSERT INTO newsletter_state DEFAULT VALUES;
