-- Phase 1: Konten, Gebäude, Fahrzeuge, Einsätze, Funk, Buchungen, Jobs, Ortsdaten.
-- Alle Zeitstempel sind timestamptz (intern UTC).
CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE users (
    id               bigserial PRIMARY KEY,
    name             text        NOT NULL,
    email            text        NOT NULL,
    password_hash    text        NOT NULL,
    role             text        NOT NULL DEFAULT 'PLAYER'
                     CHECK (role IN ('PLAYER', 'SUPPORT', 'CONTENT_EDITOR', 'MODERATOR', 'ADMIN', 'OWNER')),
    credits          bigint      NOT NULL DEFAULT 0 CHECK (credits >= 0),
    premium_currency bigint      NOT NULL DEFAULT 0 CHECK (premium_currency >= 0),
    game_speed       smallint    NOT NULL DEFAULT 1 CHECK (game_speed BETWEEN 0 AND 2),
    settings_json    jsonb       NOT NULL DEFAULT '{}',
    created_at       timestamptz NOT NULL DEFAULT now(),
    last_seen        timestamptz NOT NULL DEFAULT now(),
    banned_until     timestamptz
);
CREATE UNIQUE INDEX users_name_uq ON users (lower(name));
CREATE UNIQUE INDEX users_email_uq ON users (lower(email));

-- Inhalte (datengetrieben, später im Admin-Bereich pflegbar)
CREATE TABLE vehicle_roles (
    key          text PRIMARY KEY,
    label        text NOT NULL,
    label_plural text NOT NULL
);
CREATE TABLE building_types (
    id              bigserial PRIMARY KEY,
    key             text   NOT NULL UNIQUE,
    name            text   NOT NULL,
    org             text   NOT NULL,
    base_cost       bigint NOT NULL,
    base_slots      int    NOT NULL,
    extensions_json jsonb  NOT NULL DEFAULT '[]',
    icon            text   NOT NULL
);
CREATE TABLE vehicle_types (
    id                          bigserial PRIMARY KEY,
    key                         text   NOT NULL UNIQUE,
    name                        text   NOT NULL,
    short_name                  text   NOT NULL,
    org                         text   NOT NULL,
    min_crew                    int    NOT NULL,
    max_crew                    int    NOT NULL,
    radio_code                  text   NOT NULL,
    required_trainings_json     jsonb  NOT NULL DEFAULT '[]',
    capabilities_json           jsonb  NOT NULL DEFAULT '{}',
    speed_factor                double precision NOT NULL DEFAULT 1 CHECK (speed_factor > 0),
    cost                        bigint NOT NULL,
    allowed_building_types_json jsonb  NOT NULL,
    icon                        text   NOT NULL
);
CREATE TABLE mission_templates (
    id                  bigserial PRIMARY KEY,
    key                 text    NOT NULL UNIQUE,
    keyword             text    NOT NULL,
    description         text    NOT NULL,
    org                 text    NOT NULL,
    requirements_json   jsonb   NOT NULL,
    duration_seconds    int     NOT NULL,
    credits             bigint  NOT NULL,
    unlock_json         jsonb   NOT NULL DEFAULT '{}',
    location_types_json jsonb   NOT NULL,
    weight              int     NOT NULL DEFAULT 1,
    season              text,
    active              boolean NOT NULL DEFAULT true
);
CREATE TABLE game_settings (
    key        text PRIMARY KEY,
    value_json jsonb NOT NULL
);

-- Spielstand
CREATE TABLE buildings (
    id              bigserial PRIMARY KEY,
    user_id         bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    type_id         bigint      NOT NULL REFERENCES building_types,
    name            text        NOT NULL,
    place           text        NOT NULL DEFAULT '',
    geom            geography(Point, 4326) NOT NULL,
    level           int         NOT NULL DEFAULT 1,
    extensions_json jsonb       NOT NULL DEFAULT '[]',
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX buildings_user_ix ON buildings (user_id);
CREATE INDEX buildings_geom_ix ON buildings USING gist (geom);

-- Einsätze tragen eine eigene Kopie der Vorlagenwerte. Änderungen an Vorlagen wirken dadurch nicht auf
-- laufende Einsätze, und frei definierte Einsätze (Admin) brauchen keine Vorlage.
CREATE TABLE missions (
    id                   bigserial PRIMARY KEY,
    user_id              bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    template_id          bigint      REFERENCES mission_templates ON DELETE SET NULL,
    org                  text        NOT NULL,
    keyword              text        NOT NULL,
    previous_keyword     text,
    description          text        NOT NULL,
    requirements_json    jsonb       NOT NULL,
    credits              bigint      NOT NULL,
    duration_seconds     int         NOT NULL,
    geom                 geography(Point, 4326) NOT NULL,
    address              text        NOT NULL,
    state                text        NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'DONE', 'EXPIRED')),
    work_remaining_ms    bigint      NOT NULL,
    work_ends_at         timestamptz,
    created_at           timestamptz NOT NULL,
    started_at           timestamptz,
    finished_at          timestamptz,
    version              bigint      NOT NULL DEFAULT 0
);
CREATE INDEX missions_open_ix ON missions (user_id) WHERE state = 'OPEN';
CREATE INDEX missions_geom_ix ON missions USING gist (geom);

CREATE TABLE vehicles (
    id                 bigserial PRIMARY KEY,
    user_id            bigint   NOT NULL REFERENCES users ON DELETE CASCADE,
    building_id        bigint   NOT NULL REFERENCES buildings ON DELETE CASCADE,
    type_id            bigint   NOT NULL REFERENCES vehicle_types,
    callsign           text     NOT NULL,
    crew               int      NOT NULL,
    status             smallint NOT NULL DEFAULT 2 CHECK (status BETWEEN 1 AND 8),
    current_mission_id bigint   REFERENCES missions ON DELETE SET NULL,
    route_json         jsonb,
    depart_at          timestamptz,
    arrive_at          timestamptz,
    geom               geography(Point, 4326) NOT NULL,
    version            bigint   NOT NULL DEFAULT 0
);
CREATE INDEX vehicles_user_ix ON vehicles (user_id);
CREATE INDEX vehicles_building_ix ON vehicles (building_id);
CREATE INDEX vehicles_mission_ix ON vehicles (current_mission_id) WHERE current_mission_id IS NOT NULL;
CREATE INDEX vehicles_geom_ix ON vehicles USING gist (geom);

CREATE TABLE mission_vehicles (
    mission_id bigint      NOT NULL REFERENCES missions ON DELETE CASCADE,
    vehicle_id bigint      NOT NULL REFERENCES vehicles ON DELETE CASCADE,
    state      text        NOT NULL CHECK (state IN ('ENROUTE', 'ON_SITE', 'RELEASED')),
    alarmed_at timestamptz NOT NULL,
    arrive_at  timestamptz NOT NULL,
    PRIMARY KEY (mission_id, vehicle_id)
);
CREATE INDEX mission_vehicles_vehicle_ix ON mission_vehicles (vehicle_id);

CREATE TABLE radio_messages (
    id         bigserial PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    vehicle_id bigint      NOT NULL REFERENCES vehicles ON DELETE CASCADE,
    mission_id bigint      REFERENCES missions ON DELETE SET NULL,
    status     smallint    NOT NULL,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL,
    handled    boolean     NOT NULL DEFAULT false
);
CREATE INDEX radio_messages_user_ix ON radio_messages (user_id, id DESC);
CREATE INDEX radio_messages_created_ix ON radio_messages (created_at);

CREATE TABLE transactions (
    id            bigserial PRIMARY KEY,
    user_id       bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    amount        bigint      NOT NULL,
    balance_after bigint      NOT NULL,
    reason        text        NOT NULL,
    ref_type      text,
    ref_id        bigint,
    created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX transactions_user_ix ON transactions (user_id, id DESC);

-- Geplante Ereignisse (Ankunft, Abarbeitungsende, Einsatzgenerierung ...). Sie liegen in PostgreSQL statt in
-- Redis, damit Zustandsänderung und Folge-Job in derselben Transaktion gespeichert werden.
CREATE TABLE jobs (
    id            bigserial PRIMARY KEY,
    type          text        NOT NULL,
    ref_id        bigint      NOT NULL,
    unique_key    text        UNIQUE,
    run_at        timestamptz NOT NULL,
    claimed_until timestamptz,
    attempts      int         NOT NULL DEFAULT 0,
    last_error    text
);
CREATE INDEX jobs_due_ix ON jobs (run_at);

-- Ortsdaten aus OpenStreetMap (vom Installer importiert)
CREATE TABLE places (
    id         bigserial PRIMARY KEY,
    kind       text NOT NULL,
    name       text NOT NULL,
    postcode   text NOT NULL,
    population int  NOT NULL,
    geom       geography(Point, 4326) NOT NULL
);
CREATE INDEX places_name_ix ON places (lower(name) text_pattern_ops);
CREATE INDEX places_geom_ix ON places USING gist (geom);
CREATE TABLE addresses (
    id           bigserial PRIMARY KEY,
    street       text NOT NULL,
    house_number text NOT NULL,
    postcode     text NOT NULL,
    city         text NOT NULL,
    geom         geography(Point, 4326) NOT NULL
);
CREATE INDEX addresses_geom_ix ON addresses USING gist (geom);
