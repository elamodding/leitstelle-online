-- Phase 4: Personal, Lehrgänge, Alarm- und Ausrückeordnung (AAO).

CREATE TABLE trainings (
    id               bigserial PRIMARY KEY,
    key              text   NOT NULL UNIQUE,
    name             text   NOT NULL,
    org              text   NOT NULL,
    duration_minutes int    NOT NULL CHECK (duration_minutes > 0),
    cost             bigint NOT NULL,
    school           text   NOT NULL,
    description      text   NOT NULL DEFAULT ''
);

-- Pflichtausbildungen gab es bisher nicht. NULL heißt: noch nie befüllt (siehe V3), Form: [{"key", "count"}].
ALTER TABLE vehicle_types ALTER COLUMN required_trainings_json DROP NOT NULL;
ALTER TABLE vehicle_types ALTER COLUMN required_trainings_json DROP DEFAULT;
UPDATE vehicle_types SET required_trainings_json = NULL WHERE required_trainings_json = '[]';

-- crew ist die einsatzfähige Besatzung ohne Teilnehmer laufender Lehrgänge. Beide Spalten sind aus personnel
-- abgeleitet und ändern sich nur, solange das Fahrzeug auf der Wache steht (Status 2 oder 6).
ALTER TABLE vehicles ADD COLUMN crew_trainings_json jsonb NOT NULL DEFAULT '{}';
ALTER TABLE vehicles ADD COLUMN out_of_service boolean NOT NULL DEFAULT false;

-- Hat die Wache ihr Grundpersonal schon erhalten? Bestehende Wachen bekommen es beim ersten Start.
ALTER TABLE buildings ADD COLUMN staffed boolean NOT NULL DEFAULT false;

CREATE TABLE courses (
    id          bigserial PRIMARY KEY,
    user_id     bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    building_id bigint      NOT NULL REFERENCES buildings ON DELETE CASCADE,
    training_id bigint      NOT NULL REFERENCES trainings,
    ends_at     timestamptz NOT NULL
);
CREATE INDEX courses_building_ix ON courses (building_id);

CREATE TABLE personnel (
    id             bigserial PRIMARY KEY,
    user_id        bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    building_id    bigint NOT NULL REFERENCES buildings ON DELETE CASCADE,
    vehicle_id     bigint REFERENCES vehicles ON DELETE SET NULL,
    course_id      bigint REFERENCES courses ON DELETE SET NULL,
    name           text   NOT NULL,
    trainings_json jsonb  NOT NULL DEFAULT '[]'
);
CREATE INDEX personnel_user_ix ON personnel (user_id);
CREATE INDEX personnel_building_ix ON personnel (building_id);
CREATE INDEX personnel_vehicle_ix ON personnel (vehicle_id) WHERE vehicle_id IS NOT NULL;
CREATE INDEX personnel_course_ix ON personnel (course_id) WHERE course_id IS NOT NULL;

-- requirements_json: [{"kind": "role", "key": "LF", "count": 2}], kind ist role oder type (Fahrzeugtyp).
CREATE TABLE aao_presets (
    id                bigserial PRIMARY KEY,
    user_id           bigint   NOT NULL REFERENCES users ON DELETE CASCADE,
    name              text     NOT NULL,
    hotkey            smallint CHECK (hotkey BETWEEN 1 AND 9),
    color             text     NOT NULL,
    requirements_json jsonb    NOT NULL,
    sort              int      NOT NULL,
    UNIQUE (user_id, hotkey)
);
CREATE INDEX aao_presets_user_ix ON aao_presets (user_id, sort);
