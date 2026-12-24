-- Globale Großschadenslagen: Großlagen ohne Verbund, an denen alle Spieler gemeinsam arbeiten. user_id nennt nur,
-- in wessen Namen sie begann (Teammitglied oder Inhaber beim automatischen Start).
ALTER TABLE missions ADD COLUMN global boolean NOT NULL DEFAULT false;
ALTER TABLE missions ADD CONSTRAINT missions_global_ck CHECK (NOT global OR major AND alliance_id IS NULL);
-- Umfang: Anforderungen, Vergütung und Personen der Vorlage mal diesem Wert, auch nach einer Eskalation.
ALTER TABLE missions ADD COLUMN scale int NOT NULL DEFAULT 1 CHECK (scale BETWEEN 1 AND 50);
-- Nur bei globalen Lagen steht das Ende von Anfang an fest.
ALTER TABLE missions ADD COLUMN expires_at timestamptz;
CREATE INDEX missions_global_ix ON missions (created_at) WHERE global;

-- Werbung eines Verbunds auf dem Discord-Server, bezahlt aus der Verbundskasse.
CREATE TABLE alliance_ads (
    id          bigserial PRIMARY KEY,
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint      REFERENCES users ON DELETE SET NULL,
    text        text        NOT NULL,
    days        int         NOT NULL,
    price       bigint      NOT NULL,
    total       int         NOT NULL,
    sent        int         NOT NULL DEFAULT 0,
    next_at     timestamptz NOT NULL,
    state       text        NOT NULL DEFAULT 'RUNNING' CHECK (state IN ('RUNNING', 'DONE', 'STOPPED')),
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX alliance_ads_alliance_ix ON alliance_ads (alliance_id, id DESC);
-- Immer nur eine laufende Werbung je Verbund.
CREATE UNIQUE INDEX alliance_ads_running_ux ON alliance_ads (alliance_id) WHERE state = 'RUNNING';
