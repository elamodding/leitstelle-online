-- Klinikbetrieb: Jede Klinik behandelt ihre Patienten von selbst, in ihren Bereichen und mit Wartezeiten.
CREATE TABLE clinics (
    building_id   bigint PRIMARY KEY REFERENCES buildings ON DELETE CASCADE,
    rating        double precision NOT NULL DEFAULT 70,
    next_arrival  timestamptz NOT NULL DEFAULT now(),
    pending       bigint NOT NULL DEFAULT 0,
    pending_count int NOT NULL DEFAULT 0,
    settle_at     timestamptz
);
CREATE INDEX clinics_arrival_ix ON clinics (next_arrival);
CREATE INDEX clinics_settle_ix ON clinics (settle_at) WHERE settle_at IS NOT NULL;

-- state: STAY = in der Klinik, TRANSFER = wird verlegt, LEFT = entlassen
CREATE TABLE clinic_cases (
    id            bigserial PRIMARY KEY,
    building_id   bigint NOT NULL REFERENCES buildings ON DELETE CASCADE,
    person_id     bigint UNIQUE REFERENCES mission_persons ON DELETE SET NULL,
    name          text NOT NULL,
    diagnosis     text NOT NULL,
    condition_key text,
    severity      int NOT NULL,
    department    text,
    origin        text NOT NULL CHECK (origin IN ('RESCUE', 'WALK_IN')),
    transferred   boolean NOT NULL DEFAULT false,
    state         text NOT NULL DEFAULT 'STAY' CHECK (state IN ('STAY', 'TRANSFER', 'LEFT')),
    suitable      boolean NOT NULL,
    arrived_at    timestamptz NOT NULL,
    ends_at       timestamptz NOT NULL,
    transfer_due  timestamptz,
    steps_json    text NOT NULL,
    waited        int NOT NULL DEFAULT 0,
    credits       bigint NOT NULL DEFAULT 0,
    -- false = aus einem Testeinsatz oder einer Übung
    paid          boolean NOT NULL DEFAULT true
);
CREATE INDEX clinic_cases_building_ix ON clinic_cases (building_id, state, ends_at);
CREATE INDEX clinic_cases_ends_ix ON clinic_cases (ends_at) WHERE state = 'STAY';
CREATE INDEX clinic_cases_transfer_ix ON clinic_cases (transfer_due) WHERE transfer_due IS NOT NULL;

-- Verlegungen in eine andere Klinik, samt Rückfahrt des Krankenwagens
CREATE TABLE clinic_trips (
    id          bigserial PRIMARY KEY,
    building_id bigint NOT NULL REFERENCES buildings ON DELETE CASCADE,
    target_id   bigint NOT NULL REFERENCES buildings ON DELETE CASCADE,
    case_id     bigint NOT NULL REFERENCES clinic_cases ON DELETE CASCADE,
    route_json  text NOT NULL,
    depart_at   timestamptz NOT NULL,
    arrive_at   timestamptz NOT NULL,
    back_at     timestamptz NOT NULL,
    arrived     boolean NOT NULL DEFAULT false
);
CREATE INDEX clinic_trips_building_ix ON clinic_trips (building_id);
CREATE INDEX clinic_trips_target_ix ON clinic_trips (target_id);
CREATE INDEX clinic_trips_case_ix ON clinic_trips (case_id);

CREATE TABLE clinic_days (
    building_id   bigint NOT NULL REFERENCES buildings ON DELETE CASCADE,
    day           date NOT NULL,
    rescue        int NOT NULL DEFAULT 0,
    walk_ins      int NOT NULL DEFAULT 0,
    transfers_in  int NOT NULL DEFAULT 0,
    transfers_out int NOT NULL DEFAULT 0,
    discharged    int NOT NULL DEFAULT 0,
    operations    int NOT NULL DEFAULT 0,
    births        int NOT NULL DEFAULT 0,
    waited        bigint NOT NULL DEFAULT 0,
    credits       bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (building_id, day)
);

-- Vorhandene Erweiterungen bekommen ihre Bereiche, neue kommen dazu. Neue Installationen haben beides aus den Startdaten.
UPDATE building_types SET properties_json = properties_json || '{"clinic": {"stations": {"EMERGENCY": 3, "SHOCK": 1, "IMAGING": 1, "THEATRE": 1, "INTENSIVE": 1}}}'::jsonb WHERE key = 'krankenhaus' AND NOT jsonb_exists(properties_json, 'clinic');
UPDATE building_types SET properties_json = properties_json || '{"clinic": {"stations": {"EMERGENCY": 6, "SHOCK": 2, "IMAGING": 3, "THEATRE": 4, "CATH": 2, "INTENSIVE": 6, "STROKE": 4, "DELIVERY": 2}, "ambulances": 2, "speed": 10}}'::jsonb WHERE key = 'bundeswehrkrankenhaus' AND NOT jsonb_exists(properties_json, 'clinic');
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE WHEN jsonb_exists(x, 'clinic') OR v.clinics -> (x ->> 'key') IS NULL THEN x
        ELSE x || jsonb_build_object('clinic', v.clinics -> (x ->> 'key')) END ORDER BY n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e (x, n), (SELECT '{"intensivstation": {"stations": {"INTENSIVE": 4}}, "gynaekologie": {"stations": {"DELIVERY": 1}}, "unfallchirurgie": {"stations": {"SHOCK": 1}}, "neurologie": {"stations": {"STROKE": 2}}, "neurochirurgie": {"stations": {"THEATRE": 1}}, "kardiologie": {"stations": {"CATH": 1}}, "kardiochirurgie": {"stations": {"THEATRE": 1}}, "paediatrie": {"stations": {"EMERGENCY": 1}}, "bettenhaus": {"stations": {"EMERGENCY": 1}}, "grosskrankenhaus": {"stations": {"EMERGENCY": 2, "IMAGING": 1, "THEATRE": 1}}}'::jsonb AS clinics) v)
WHERE key = 'krankenhaus' AND jsonb_array_length(extensions_json) > 0;
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE WHEN jsonb_exists(x, 'clinic') OR v.clinics -> (x ->> 'key') IS NULL THEN x
        ELSE x || jsonb_build_object('clinic', v.clinics -> (x ->> 'key')) END ORDER BY n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e (x, n), (SELECT '{"bettenhaus": {"stations": {"EMERGENCY": 2}}, "bettenhaus-2": {"stations": {"EMERGENCY": 2, "THEATRE": 1}}, "intensivstation": {"stations": {"INTENSIVE": 8}}}'::jsonb AS clinics) v)
WHERE key = 'bundeswehrkrankenhaus' AND jsonb_array_length(extensions_json) > 0;
UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(n ORDER BY o), '[]') FROM jsonb_array_elements('[{"key": "zentrale-notaufnahme", "name": "Zentrale Notaufnahme", "cost": 90000, "minutes": 240, "clinic": {"stations": {"EMERGENCY": 4, "SHOCK": 1}, "walkIns": 30}}, {"key": "op-trakt", "name": "OP-Trakt mit zwei Sälen", "cost": 150000, "minutes": 480, "clinic": {"stations": {"THEATRE": 2}}}, {"key": "radiologie", "name": "Radiologie mit CT und MRT", "cost": 90000, "minutes": 300, "clinic": {"stations": {"IMAGING": 2}}}, {"key": "zentrallabor", "name": "Zentrallabor", "cost": 60000, "minutes": 180, "clinic": {"speed": 10}}, {"key": "herzkatheterlabor", "name": "Zweites Herzkatheterlabor", "cost": 80000, "minutes": 300, "requires": ["kardiologie"], "clinic": {"stations": {"CATH": 1}}}, {"key": "stroke-unit", "name": "Stroke Unit mit 4 Plätzen", "cost": 80000, "minutes": 300, "requires": ["neurologie"], "clinic": {"stations": {"STROKE": 4}}}, {"key": "kreisssaal", "name": "Zwei weitere Kreißsäle", "cost": 70000, "minutes": 240, "requires": ["gynaekologie"], "clinic": {"stations": {"DELIVERY": 2}, "walkIns": 10}}, {"key": "ambulanzzentrum", "name": "Ambulanzzentrum", "cost": 80000, "minutes": 240, "clinic": {"stations": {"EMERGENCY": 2}, "walkIns": 50}}, {"key": "verlegungsdienst", "name": "Verlegungsdienst mit 2 Krankenwagen", "cost": 75000, "minutes": 180, "clinic": {"ambulances": 2}}]'::jsonb) WITH ORDINALITY AS a (n, o)
        WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) x WHERE x ->> 'key' = n ->> 'key')
          AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements_text(coalesce(n -> 'requires', '[]')) r
              WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) x WHERE x ->> 'key' = r)))
WHERE key = 'krankenhaus';
UPDATE building_types t SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(n ORDER BY o), '[]') FROM jsonb_array_elements('[{"key": "op-trakt", "name": "OP-Trakt mit zwei Sälen", "cost": 150000, "minutes": 480, "clinic": {"stations": {"THEATRE": 2}}}, {"key": "zentrallabor", "name": "Zentrallabor", "cost": 60000, "minutes": 180, "clinic": {"speed": 10}}, {"key": "ambulanzzentrum", "name": "Ambulanzzentrum für Zivilpatienten", "cost": 80000, "minutes": 240, "clinic": {"stations": {"EMERGENCY": 2}, "walkIns": 50}}]'::jsonb) WITH ORDINALITY AS a (n, o)
        WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) x WHERE x ->> 'key' = n ->> 'key'))
WHERE key = 'bundeswehrkrankenhaus';

-- Eine NEA 200 ohne ausgebildete Besatzung zählt wie jede andere Netzersatzanlage.
UPDATE equipment_types SET capabilities_json = capabilities_json || '{"untrainedRoles": ["NEA"]}'::jsonb
WHERE key IN ('anh-nea-200', 'ab-nea-200', 'thw-anh-nea-200') AND capabilities_json -> 'roles' @> '["NEA"]'::jsonb;
