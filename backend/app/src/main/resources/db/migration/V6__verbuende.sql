-- Phase 5: Verbünde mit Rängen, Kasse, Chat, freigegebenen Einsätzen, Großlagen und Verbundsgebäuden.

-- version steigt mit jeder Änderung am Verbund, seinen Mitgliedern oder der Kasse. Der Client verwirft damit
-- Ereignisse, die sich unterwegs überholt haben.
CREATE TABLE alliances (
    id          bigserial PRIMARY KEY,
    name        text        NOT NULL,
    tag         text        NOT NULL,
    description text        NOT NULL DEFAULT '',
    rules       text        NOT NULL DEFAULT '',
    notice      text        NOT NULL DEFAULT '',
    treasury    bigint      NOT NULL DEFAULT 0 CHECK (treasury >= 0),
    tax_percent smallint    NOT NULL DEFAULT 0 CHECK (tax_percent BETWEEN 0 AND 50),
    created_by  bigint      REFERENCES users ON DELETE SET NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX alliances_name_uq ON alliances (lower(name));
CREATE UNIQUE INDEX alliances_tag_uq ON alliances (lower(tag));

-- Ein Spieler gehört höchstens einem Verbund an.
CREATE TABLE alliance_members (
    user_id     bigint      PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    rank        text        NOT NULL
                CHECK (rank IN ('LEADER', 'CO_LEADER', 'TRAINING', 'FINANCE', 'MODERATION', 'MEMBER')),
    joined_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX alliance_members_alliance_ix ON alliance_members (alliance_id);
CREATE UNIQUE INDEX alliance_members_leader_uq ON alliance_members (alliance_id) WHERE rank = 'LEADER';

-- Bewerbungen von Spielern und Einladungen an Spieler.
CREATE TABLE alliance_requests (
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    kind        text        NOT NULL CHECK (kind IN ('APPLICATION', 'INVITATION')),
    message     text        NOT NULL DEFAULT '',
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (alliance_id, user_id)
);
CREATE INDEX alliance_requests_user_ix ON alliance_requests (user_id);

-- Die Abgabe fällt bei jedem Einsatz an und wird deshalb je Mitglied und Tag in einer Zeile gesammelt (tax_day).
CREATE TABLE alliance_transactions (
    id          bigserial PRIMARY KEY,
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint      REFERENCES users ON DELETE SET NULL,
    amount      bigint      NOT NULL,
    reason      text        NOT NULL,
    tax_day     date,
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (alliance_id, user_id, tax_day)
);
CREATE INDEX alliance_transactions_ix ON alliance_transactions (alliance_id, id DESC);

-- Ein Gebäude gehört entweder einem Spieler oder einem Verbund.
ALTER TABLE buildings ALTER COLUMN user_id DROP NOT NULL;
ALTER TABLE buildings ADD COLUMN alliance_id bigint REFERENCES alliances ON DELETE CASCADE;
ALTER TABLE buildings ADD CONSTRAINT buildings_owner_ck CHECK (num_nonnulls(user_id, alliance_id) = 1);
CREATE INDEX buildings_alliance_ix ON buildings (alliance_id) WHERE alliance_id IS NOT NULL;

-- Ein Lehrgang läuft weiter, wenn der Verbund samt Schule aufgelöst wird.
ALTER TABLE courses ALTER COLUMN building_id DROP NOT NULL;
ALTER TABLE courses DROP CONSTRAINT courses_building_id_fkey;
ALTER TABLE courses ADD CONSTRAINT courses_building_id_fkey
    FOREIGN KEY (building_id) REFERENCES buildings ON DELETE SET NULL;

-- alliance_id gesetzt heißt: für den Verbund freigegeben. Großlagen (major) gehören dem Verbund, user_id nennt dann
-- nur, wer sie gestartet hat.
ALTER TABLE mission_templates ADD COLUMN major boolean NOT NULL DEFAULT false;
ALTER TABLE missions ADD COLUMN alliance_id bigint REFERENCES alliances ON DELETE SET NULL;
ALTER TABLE missions ADD COLUMN major boolean NOT NULL DEFAULT false;
CREATE INDEX missions_alliance_ix ON missions (alliance_id, id DESC) WHERE alliance_id IS NOT NULL;

-- recipient_id gesetzt heißt: geflüstert, nur für die beiden Beteiligten sichtbar.
-- Gemeldete Nachrichten überstehen das Auflösen des Verbunds, alliance_id ist dann leer.
CREATE TABLE chat_messages (
    id           bigserial PRIMARY KEY,
    alliance_id  bigint      REFERENCES alliances ON DELETE SET NULL,
    user_id      bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    recipient_id bigint      REFERENCES users ON DELETE CASCADE,
    mission_id   bigint      REFERENCES missions ON DELETE SET NULL,
    text         text        NOT NULL,
    created_at   timestamptz NOT NULL,
    deleted_by   bigint      REFERENCES users ON DELETE SET NULL
);
CREATE INDEX chat_messages_alliance_ix ON chat_messages (alliance_id, id DESC);
CREATE INDEX chat_messages_created_ix ON chat_messages (created_at);

-- Gemeldete Nachrichten. Bearbeitet werden sie mit der Admin-Oberfläche.
CREATE TABLE chat_reports (
    message_id bigint      NOT NULL REFERENCES chat_messages ON DELETE CASCADE,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (message_id, user_id)
);
