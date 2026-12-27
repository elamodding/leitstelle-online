-- Kontrollstellen und Übungen setzt der Spieler selbst an.
ALTER TABLE missions DROP CONSTRAINT IF EXISTS missions_special_check;
ALTER TABLE missions ADD CONSTRAINT missions_special_check
    CHECK (special IN ('ADMIN', 'EVENT', 'TEST', 'ALLIANCE_EVENT', 'CHECKPOINT', 'EXERCISE'));
CREATE INDEX missions_own_operations ON missions (user_id, created_at) WHERE special IN ('CHECKPOINT', 'EXERCISE');

-- Gespeicherte Strecken für Streifenfahrten
CREATE TABLE patrol_routes (
    id          bigserial PRIMARY KEY,
    user_id     bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    name        text   NOT NULL,
    -- [[Breite, Länge], ...]
    points_json jsonb  NOT NULL
);
CREATE INDEX patrol_routes_user_ix ON patrol_routes (user_id);

-- Fahrzeuge, die gerade Streife fahren. Jede neue Fahrt oder die Ankunft auf der Wache beendet sie.
CREATE TABLE patrol_runs (
    vehicle_id bigint PRIMARY KEY REFERENCES vehicles ON DELETE CASCADE,
    route_id   bigint REFERENCES patrol_routes ON DELETE SET NULL,
    name       text NOT NULL
);
