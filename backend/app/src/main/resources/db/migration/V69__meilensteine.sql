-- Meilensteine der Gemeinschaft: so viele Spieler zugleich oder so viele Registrierungen. Jeder zählt nur einmal.
-- skipped: übersprungen, weil gleichzeitig ein höherer erreicht war. Dafür gibt es weder Belohnung noch Nachricht.
CREATE TABLE milestones (
    id         bigserial   PRIMARY KEY,
    kind       text        NOT NULL CHECK (kind IN ('ONLINE', 'PLAYERS')),
    count      int         NOT NULL,
    reached_at timestamptz NOT NULL DEFAULT now(),
    skipped    boolean     NOT NULL,
    reward_id  bigint      REFERENCES special_rewards ON DELETE SET NULL,
    UNIQUE (kind, count)
);

-- Eigene Stufen, Texte und Laufzeit. Ohne Zeile gilt der Auslieferungszustand des Spiels.
CREATE TABLE milestone_plan (
    id        boolean PRIMARY KEY DEFAULT true CHECK (id),
    plan_json jsonb   NOT NULL
);
