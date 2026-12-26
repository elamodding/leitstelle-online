-- Jeder Verbund hat eigene Ränge. Oben steht immer die Leitung, unten der Rang für neue Mitglieder.
CREATE TABLE alliance_ranks (
    id          bigserial PRIMARY KEY,
    alliance_id bigint   NOT NULL REFERENCES alliances ON DELETE CASCADE,
    name        text     NOT NULL,
    color       text     NOT NULL CHECK (color ~ '^#[0-9a-f]{6}$'),
    -- 0 ist die Leitung, größere Zahlen stehen darunter.
    position    smallint NOT NULL,
    kind        text     NOT NULL CHECK (kind IN ('LEADER', 'CUSTOM', 'MEMBER')),
    -- Die Leitung darf immer alles, bei ihr bleibt das Feld leer.
    rights      text[]   NOT NULL DEFAULT '{}',
    UNIQUE (alliance_id, id)
);
CREATE UNIQUE INDEX alliance_ranks_fixed_uq ON alliance_ranks (alliance_id, kind) WHERE kind <> 'CUSTOM';

-- Bisher gab es überall dieselben sechs Ränge. Sie bleiben als Anfang bestehen, mit denselben Rechten.
CREATE TEMP TABLE old_ranks (key text, name text, color text, position smallint, kind text, rights text[]) ON COMMIT DROP;
INSERT INTO old_ranks VALUES
    ('LEADER', 'Leitung', '#e3121b', 0, 'LEADER', '{}'),
    ('CO_LEADER', 'Co-Leitung', '#f76707', 1, 'CUSTOM', '{PROFILE,NOTICE,MEMBERS,RANKS,FINANCE,SCHOOLS,MAJOR,CHAT}'),
    ('TRAINING', 'Ausbildung', '#fab005', 2, 'CUSTOM', '{SCHOOLS,MAJOR}'),
    ('FINANCE', 'Finanzen', '#40c057', 3, 'CUSTOM', '{FINANCE,SCHOOLS}'),
    ('MODERATION', 'Moderation', '#cc5de8', 4, 'CUSTOM', '{NOTICE,MEMBERS,CHAT}'),
    ('MEMBER', 'Mitglied', '#adb5bd', 5, 'MEMBER', '{}');
INSERT INTO alliance_ranks (alliance_id, name, color, position, kind, rights)
SELECT a.id, o.name, o.color, o.position, o.kind, o.rights FROM alliances a CROSS JOIN old_ranks o ORDER BY a.id, o.position;

ALTER TABLE alliance_members ADD COLUMN rank_id bigint, ADD COLUMN leader boolean NOT NULL DEFAULT false;
UPDATE alliance_members m SET rank_id = r.id, leader = o.key = 'LEADER'
FROM old_ranks o JOIN alliance_ranks r ON r.position = o.position WHERE o.key = m.rank AND r.alliance_id = m.alliance_id;
ALTER TABLE alliance_members ALTER COLUMN rank_id SET NOT NULL, DROP COLUMN rank,
    ADD CONSTRAINT alliance_members_rank_fk FOREIGN KEY (alliance_id, rank_id) REFERENCES alliance_ranks (alliance_id, id);
CREATE UNIQUE INDEX alliance_members_leader_uq ON alliance_members (alliance_id) WHERE leader;

-- Aussehen und Aufnahme.
CREATE TABLE alliance_images (
    id          uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    kind        text        NOT NULL CHECK (kind IN ('LOGO', 'BANNER')),
    media_type  text        NOT NULL,
    data        bytea       NOT NULL,
    user_id     bigint      REFERENCES users ON DELETE SET NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (alliance_id, kind)
);
CREATE INDEX alliance_images_user_ix ON alliance_images (user_id);
ALTER TABLE alliances
    ADD COLUMN color        text    NOT NULL DEFAULT '#e3121b' CHECK (color ~ '^#[0-9a-f]{6}$'),
    ADD COLUMN motto        text    NOT NULL DEFAULT '',
    -- Geht neuen Mitgliedern ins Postfach.
    ADD COLUMN welcome      text    NOT NULL DEFAULT '',
    ADD COLUMN applications boolean NOT NULL DEFAULT true;

-- Für die Übersicht: beendete gemeinsame Einsätze.
CREATE INDEX missions_alliance_done_ix ON missions (alliance_id, finished_at) WHERE state = 'DONE' AND alliance_id IS NOT NULL;
