-- Bauplan einer Wache: Ausbauten und Fahrzeuge, die nach und nach von selbst dazukommen.
CREATE TABLE blueprints (
    id           bigserial PRIMARY KEY,
    user_id      bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    building_id  bigint      NOT NULL UNIQUE REFERENCES buildings (id) ON DELETE CASCADE,
    paused       boolean     NOT NULL DEFAULT false,
    -- So viele Credits bleiben dem Spieler immer.
    keep         bigint      NOT NULL DEFAULT 0,
    -- Ausbaustufe, Schlüssel der Erweiterungen, Fahrzeuge und Ausrüstung mit bestellter und noch fehlender Zahl
    content_json jsonb       NOT NULL,
    -- Warum es gerade nicht weitergeht
    note         text,
    next_at      timestamptz NOT NULL DEFAULT now(),
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX blueprints_user_ix ON blueprints (user_id);
CREATE INDEX blueprints_next_ix ON blueprints (next_at) WHERE NOT paused;
