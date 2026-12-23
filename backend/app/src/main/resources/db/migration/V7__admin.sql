-- Phase 6: Teamrechte, Zwei-Faktor-Anmeldung, Audit-Log, Live-Einsätze, Inhalts-Editor, Postfach, Statistik.

-- Konto
ALTER TABLE users ADD COLUMN totp_secret text;
-- Zuletzt benutztes Zeitfenster, damit ein Code nur einmal gilt.
ALTER TABLE users ADD COLUMN totp_step bigint NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN ban_reason text;
ALTER TABLE users ADD COLUMN muted_until timestamptz;
ALTER TABLE users ADD COLUMN premium_until timestamptz;
ALTER TABLE users ADD COLUMN admin_notes text NOT NULL DEFAULT '';
CREATE INDEX users_created_ix ON users (created_at);

-- Die Rolle OWNER darf immer alles und steht deshalb nicht hier.
CREATE TABLE role_permissions (
    role       text NOT NULL,
    permission text NOT NULL,
    PRIMARY KEY (role, permission)
);
INSERT INTO role_permissions (role, permission) VALUES
    ('ADMIN', 'DASHBOARD'), ('ADMIN', 'LIVE_VIEW'), ('ADMIN', 'LIVE_CONTROL'), ('ADMIN', 'PLAYERS_VIEW'),
    ('ADMIN', 'PLAYERS_EDIT'), ('ADMIN', 'PLAYERS_MONEY'), ('ADMIN', 'PLAYERS_ACCOUNT'),
    ('ADMIN', 'PLAYERS_LOGIN'), ('ADMIN', 'PLAYERS_DELETE'), ('ADMIN', 'BULK'), ('ADMIN', 'ALLIANCES'),
    ('ADMIN', 'CONTENT'), ('ADMIN', 'AUDIT'),
    ('MODERATOR', 'DASHBOARD'), ('MODERATOR', 'LIVE_VIEW'), ('MODERATOR', 'PLAYERS_VIEW'),
    ('MODERATOR', 'PLAYERS_ACCOUNT'),
    ('CONTENT_EDITOR', 'DASHBOARD'), ('CONTENT_EDITOR', 'CONTENT'),
    ('SUPPORT', 'DASHBOARD'), ('SUPPORT', 'LIVE_VIEW'), ('SUPPORT', 'PLAYERS_VIEW');

CREATE TABLE admin_audit_log (
    id          bigserial PRIMARY KEY,
    admin_id    bigint      REFERENCES users ON DELETE SET NULL,
    admin_name  text        NOT NULL,
    action      text        NOT NULL,
    target_type text        NOT NULL,
    target_id   text,
    target_name text,
    reason      text,
    before_json jsonb,
    after_json  jsonb,
    ip          text,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX admin_audit_target_ix ON admin_audit_log (target_type, target_id, id DESC);

-- Anmeldungen, auch fehlgeschlagene. Wird nach 90 Tagen gelöscht.
CREATE TABLE login_log (
    id         bigserial PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    kind       text        NOT NULL CHECK (kind IN ('REGISTER', 'LOGIN', 'FAILED', 'ADMIN')),
    ip         text        NOT NULL,
    user_agent text        NOT NULL DEFAULT '',
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX login_log_user_ix ON login_log (user_id, id DESC);
CREATE INDEX login_log_ip_ix ON login_log (ip);

-- Postfach
CREATE TABLE inbox_messages (
    id         bigserial PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    title      text        NOT NULL,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    read_at    timestamptz
);
CREATE INDEX inbox_messages_user_ix ON inbox_messages (user_id, id DESC);

-- Vom Team erzeugte Einsätze. Sie zählen nicht zur Höchstzahl und lösen keine Wartezeit für Großlagen aus.
ALTER TABLE missions ADD COLUMN special text CHECK (special IN ('ADMIN', 'EVENT', 'TEST'));
-- Sonderbelohnung, in credits schon enthalten. Sie bleibt erhalten, wenn der Einsatz eskaliert.
ALTER TABLE missions ADD COLUMN bonus_credits bigint NOT NULL DEFAULT 0;

CREATE TABLE deployments (
    id           bigserial PRIMARY KEY,
    created_by   bigint      REFERENCES users ON DELETE SET NULL,
    title        text        NOT NULL,
    request_json jsonb       NOT NULL,
    run_at       timestamptz NOT NULL,
    state        text        NOT NULL DEFAULT 'PLANNED' CHECK (state IN ('PLANNED', 'STARTED', 'CANCELLED', 'FAILED')),
    error        text,
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE deployment_items (
    id            bigserial PRIMARY KEY,
    deployment_id bigint NOT NULL REFERENCES deployments ON DELETE CASCADE,
    user_id       bigint REFERENCES users ON DELETE CASCADE,
    alliance_id   bigint REFERENCES alliances ON DELETE CASCADE,
    state         text   NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'DONE', 'FAILED')),
    mission_id    bigint REFERENCES missions ON DELETE SET NULL,
    error         text
);
CREATE INDEX deployment_items_deployment_ix ON deployment_items (deployment_id);

-- Massenaktionen laufen in Schritten, last_user_id ist der zuletzt bearbeitete Spieler.
CREATE TABLE bulk_actions (
    id           bigserial PRIMARY KEY,
    created_by   bigint      REFERENCES users ON DELETE SET NULL,
    request_json jsonb       NOT NULL,
    last_user_id bigint      NOT NULL DEFAULT 0,
    done         int         NOT NULL DEFAULT 0,
    skipped      int         NOT NULL DEFAULT 0,
    total        int         NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    finished_at  timestamptz
);

-- Nicht mehr aktive Typen bleiben bei Spielern bestehen, sind aber nicht mehr zu kaufen.
ALTER TABLE building_types ADD COLUMN active boolean NOT NULL DEFAULT true;
ALTER TABLE vehicle_types ADD COLUMN active boolean NOT NULL DEFAULT true;
ALTER TABLE trainings ADD COLUMN active boolean NOT NULL DEFAULT true;

-- Frühere Stände bearbeiteter Inhalte im Format der Seed-Dateien.
CREATE TABLE content_versions (
    id         bigserial PRIMARY KEY,
    kind       text        NOT NULL,
    key        text        NOT NULL,
    data_json  jsonb       NOT NULL,
    admin_name text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX content_versions_ix ON content_versions (kind, key, id DESC);

-- Messwerte für die Diagramme im Dashboard, alle fünf Minuten.
CREATE TABLE stats_samples (
    at            timestamptz PRIMARY KEY,
    online        int    NOT NULL,
    open_missions int    NOT NULL,
    credits_total bigint NOT NULL
);
CREATE INDEX missions_created_ix ON missions (created_at);
CREATE INDEX mission_vehicles_alarmed_ix ON mission_vehicles (alarmed_at);
