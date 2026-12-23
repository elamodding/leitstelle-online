-- Freiwillige Feuerwehr (true) oder Berufsfeuerwehr. Vorhandene Wachen rücken weiter sofort aus.
ALTER TABLE buildings ADD COLUMN volunteer boolean NOT NULL DEFAULT false;
ALTER TABLE buildings ADD COLUMN volunteer_changed_at timestamptz;
-- Zusätzliche Stellplätze außerhalb von Grundausstattung und Erweiterungen.
ALTER TABLE buildings ADD COLUMN bonus_slots int NOT NULL DEFAULT 0 CHECK (bonus_slots >= 0);

-- Eine Feuerwache beginnt mit einem Stellplatz. Vorhandene Wachen behalten ihre bisherigen. Im Admin-Bereich
-- bearbeitete Gebäudetypen bleiben, wie sie sind.
WITH changed AS (
    SELECT id, base_slots FROM building_types t
    WHERE key = 'feuerwache' AND base_slots > 1
      AND NOT EXISTS (SELECT 1 FROM content_versions v WHERE v.kind = 'building-types' AND v.key = t.key)
), kept AS (
    UPDATE buildings b SET bonus_slots = (c.base_slots - 1) * b.level FROM changed c WHERE b.type_id = c.id
)
UPDATE building_types t SET base_slots = 1, base_cost = 50000, extensions_json = '[
    {"key": "stellplatz-2", "name": "2. Stellplatz", "cost": 10000, "slots": 1},
    {"key": "stellplatz-3", "name": "3. Stellplatz", "cost": 10000, "slots": 1},
    {"key": "stellplatz-4", "name": "4. Stellplatz", "cost": 10000, "slots": 1},
    {"key": "stellplatz-5", "name": "5. Stellplatz", "cost": 15000, "slots": 1},
    {"key": "stellplatz-6", "name": "6. Stellplatz", "cost": 20000, "slots": 1}]'::jsonb
FROM changed c WHERE t.id = c.id;

-- Neue Eigenschaften, die es im Editor bisher nicht gab.
UPDATE building_types SET properties_json = properties_json || '{"volunteerOption": true}' WHERE key = 'feuerwache';
UPDATE vehicle_types SET capabilities_json = capabilities_json || '{"starter": true}'
    WHERE key IN ('tsf-w', 'lf-20', 'hlf-20');

-- Personal kommt über Werbung (Berufsfeuerwehr und andere Wachen, kostet Credits) oder über
-- Öffentlichkeitsarbeit (Freiwillige Feuerwehr, kostenlos, vom Spieler beschrieben und danach bewertet).
CREATE TABLE campaigns (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    building_id bigint NOT NULL REFERENCES buildings (id) ON DELETE CASCADE,
    kind        text NOT NULL CHECK (kind IN ('PAID', 'PUBLIC')),
    state       text NOT NULL CHECK (state IN ('RUNNING', 'DONE', 'REJECTED')),
    strength    int NOT NULL CHECK (strength BETWEEN 0 AND 5),
    days        int NOT NULL CHECK (days BETWEEN 1 AND 3),
    -- Vom Spieler beschriebene Aktion und Begründung der Bewertung.
    description text,
    reason      text,
    rated_by    text CHECK (rated_by IN ('AI', 'RULES')),
    -- planned: so viele Personen melden sich insgesamt, reported: bisher, joined: davon aufgenommen.
    planned     int NOT NULL DEFAULT 0,
    reported    int NOT NULL DEFAULT 0,
    joined      int NOT NULL DEFAULT 0,
    started_at  timestamptz NOT NULL,
    ends_at     timestamptz NOT NULL
);
CREATE UNIQUE INDEX campaigns_running_ux ON campaigns (building_id) WHERE state = 'RUNNING';
CREATE INDEX campaigns_user_ix ON campaigns (user_id, started_at DESC);
CREATE INDEX campaigns_ai_ix ON campaigns (started_at) WHERE rated_by = 'AI';

-- Einstellen gegen Credits gibt es nicht mehr.
DELETE FROM game_settings WHERE key = 'economy.hireCost';

-- Lagemeldungen per Sprechwunsch: request nennt, was ein offener Sprechwunsch ankündigt, sonst NULL (Transportziel).
ALTER TABLE radio_messages ADD COLUMN request text CHECK (request IN ('SITUATION', 'PROGRESS'));
CREATE INDEX radio_messages_request_ix ON radio_messages (mission_id, user_id) WHERE request IS NOT NULL;

-- Aus „Notrufe ja oder nein“ werden drei Stufen. Vorhandene Konten behalten ihr bisheriges Verhalten.
UPDATE users SET settings_json = settings_json - 'emergencyCalls'
    || jsonb_build_object('calls', CASE settings_json ->> 'emergencyCalls' WHEN 'false' THEN 'NONE' ELSE 'SOME' END);

-- Freiwillige Feuerwehr: Anfahrtswege der Einsatzkräfte zur Wache und die gerade laufende Anfahrt.
-- duty_seed legt die Dienste einer Wache fest und verlässt den Server nie, sonst ließen sie sich vorausberechnen.
ALTER TABLE buildings ADD COLUMN homes_json jsonb;
ALTER TABLE buildings ADD COLUMN muster_json jsonb;
ALTER TABLE buildings ADD COLUMN duty_seed bigint NOT NULL DEFAULT floor(random() * 1e15)::bigint;
