-- Ränge der Spieler. Punkte sind die Vergütungen aus Einsätzen und Transporten, Ausgaben kosten nie einen Rang.
CREATE TABLE player_ranks (
    id     bigserial PRIMARY KEY,
    name   text      NOT NULL,
    icon   text      NOT NULL,
    color  text      NOT NULL CHECK (color ~ '^#[0-9A-F]{6}$'),
    points bigint    NOT NULL CHECK (points >= 0),
    reward bigint    NOT NULL DEFAULT 0 CHECK (reward >= 0),
    -- Erst am Ende der Transaktion geprüft, damit zwei Ränge ihre Schwellen tauschen können.
    CONSTRAINT player_ranks_points_uq UNIQUE (points) DEFERRABLE INITIALLY DEFERRED
);

-- Auslieferungszustand, auch für „Vorgaben wiederherstellen“ und den Hard-Reset.
CREATE FUNCTION default_player_ranks() RETURNS void LANGUAGE sql AS $$
    INSERT INTO player_ranks (name, icon, color, points, reward) VALUES
        ('Neuling',             '🌱', '#81C784',         0,      0),
        ('Praktikant',          '📎', '#9CCC65',      2500,   1000),
        ('Funkschüler',         '📻', '#C0CA33',      7500,   2000),
        ('Anrufannehmer',       '📞', '#FDD835',     17500,   3000),
        ('Jungdisponent',       '🎧', '#FFB300',     35000,   4000),
        ('Disponent',           '🖥️', '#FB8C00',     65000,   5000),
        ('Stammdisponent',      '⌨️', '#F4511E',    120000,   7500),
        ('Oberdisponent',       '🚨', '#E53935',    200000,  10000),
        ('Hauptdisponent',      '🚒', '#D81B60',    350000,  15000),
        ('Funkmeister',         '📡', '#AB47BC',    600000,  20000),
        ('Lagebeobachter',      '🔭', '#7E57C2',   1000000,  30000),
        ('Lageführer',          '🗺️', '#5C6BC0',   1600000,  40000),
        ('Schichtführer',       '🕐', '#42A5F5',   2500000,  50000),
        ('Schichtleiter',       '📋', '#29B6F6',   4000000,  75000),
        ('Einsatzplaner',       '🧭', '#26C6DA',   6500000, 100000),
        ('Bereichsleiter',      '🏢', '#26A69A',  10000000, 150000),
        ('Leitstellenchef',     '⭐', '#B0BEC5',  17500000, 200000),
        ('Krisenmanager',       '🌪️', '#CFD8DC',  30000000, 250000),
        ('Landeskoordinator',   '🏅', '#FFD54F',  60000000, 350000),
        ('Leitstellenlegende',  '👑', '#FFC107', 120000000, 500000)
$$;
SELECT default_player_ranks();

-- „rank_rewarded“: höchster Punktestand, für den es schon Prämien gab. Wer beim Update schon weiter ist, bekommt nichts nachgezahlt.
ALTER TABLE users
    ADD COLUMN rank_points   bigint NOT NULL DEFAULT 0,
    ADD COLUMN rank_rewarded bigint NOT NULL DEFAULT 0;
UPDATE users u SET rank_points = t.points, rank_rewarded = t.points
FROM (SELECT user_id, sum(amount)::bigint AS points FROM transactions
      WHERE amount > 0 AND ref_type IN ('mission', 'person') GROUP BY user_id) t
WHERE t.user_id = u.id;

-- Zielgruppen gelten jetzt von einem Rang bis zu einem anderen statt für drei feste Stufen.
ALTER TABLE announcements
    ADD COLUMN rank_from bigint REFERENCES player_ranks,
    ADD COLUMN rank_to   bigint REFERENCES player_ranks;
UPDATE announcements SET
    rank_from = CASE player_level WHEN 'ADVANCED' THEN (SELECT id FROM player_ranks WHERE points = 65000)
                                  WHEN 'EXPERT' THEN (SELECT id FROM player_ranks WHERE points = 1600000) END,
    rank_to   = CASE player_level WHEN 'BEGINNER' THEN (SELECT id FROM player_ranks WHERE points = 35000)
                                  WHEN 'ADVANCED' THEN (SELECT id FROM player_ranks WHERE points = 1000000) END
WHERE audience = 'LEVEL';
-- Mit der Spalte fallen auch ihre beiden Prüfungen weg.
ALTER TABLE announcements DROP COLUMN player_level;
ALTER TABLE announcements ADD CHECK (audience <> 'LEVEL' OR rank_from IS NOT NULL OR rank_to IS NOT NULL);
-- Eine laufende Rundnachricht an eine alte Stufe ginge sonst an alle weiter.
UPDATE bulk_actions SET finished_at = now() WHERE finished_at IS NULL AND request_json ->> 'level' IS NOT NULL;

-- Rollen der alten Stufen auf Discord. Die neuen legt der Bot selbst an und verteilt sie.
UPDATE discord_settings SET options_json = options_json #- '{roleNames,level:EXPERT}' #- '{roleNames,level:ADVANCED}'
    #- '{roleNames,level:BEGINNER}';
UPDATE discord_links SET level = NULL;

-- Ränge im Team: mehr Rollen, dazu eigene Namen und Farben.
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IN (
    'PLAYER', 'TRIAL_SUPPORT', 'SUPPORT', 'SENIOR_SUPPORT', 'DESIGNER', 'CONTENT_EDITOR', 'CONTENT_LEAD', 'EVENT_MANAGER',
    'COMMUNITY_MANAGER', 'TRIAL_MODERATOR', 'MODERATOR', 'SENIOR_MODERATOR', 'HEAD_MODERATOR', 'DEVELOPER', 'ADMIN',
    'HEAD_ADMIN', 'DEPUTY_OWNER', 'OWNER'));
CREATE TABLE staff_ranks (
    role  text PRIMARY KEY,
    name  text NOT NULL,
    color text NOT NULL CHECK (color ~ '^#[0-9A-F]{6}$')
);
INSERT INTO role_permissions (role, permission) VALUES
    ('TRIAL_SUPPORT', 'TICKETS'),
    ('SENIOR_SUPPORT', 'DASHBOARD'), ('SENIOR_SUPPORT', 'LIVE_VIEW'), ('SENIOR_SUPPORT', 'PLAYERS_VIEW'),
    ('SENIOR_SUPPORT', 'TICKETS'),
    ('DESIGNER', 'DASHBOARD'), ('DESIGNER', 'CONTENT'),
    ('CONTENT_LEAD', 'DASHBOARD'), ('CONTENT_LEAD', 'CONTENT'), ('CONTENT_LEAD', 'ECONOMY'), ('CONTENT_LEAD', 'EVENTS'),
    ('EVENT_MANAGER', 'DASHBOARD'), ('EVENT_MANAGER', 'EVENTS'), ('EVENT_MANAGER', 'LIVE_VIEW'), ('EVENT_MANAGER', 'LIVE_CONTROL'),
    ('COMMUNITY_MANAGER', 'DASHBOARD'), ('COMMUNITY_MANAGER', 'COMMUNICATION'), ('COMMUNITY_MANAGER', 'TICKETS'),
    ('COMMUNITY_MANAGER', 'PLAYERS_VIEW'), ('COMMUNITY_MANAGER', 'EVENTS'),
    ('TRIAL_MODERATOR', 'DASHBOARD'), ('TRIAL_MODERATOR', 'PLAYERS_VIEW'), ('TRIAL_MODERATOR', 'MODERATION'),
    ('SENIOR_MODERATOR', 'DASHBOARD'), ('SENIOR_MODERATOR', 'LIVE_VIEW'), ('SENIOR_MODERATOR', 'PLAYERS_VIEW'),
    ('SENIOR_MODERATOR', 'PLAYERS_ACCOUNT'), ('SENIOR_MODERATOR', 'MODERATION'), ('SENIOR_MODERATOR', 'TICKETS'),
    ('HEAD_MODERATOR', 'DASHBOARD'), ('HEAD_MODERATOR', 'LIVE_VIEW'), ('HEAD_MODERATOR', 'PLAYERS_VIEW'),
    ('HEAD_MODERATOR', 'PLAYERS_ACCOUNT'), ('HEAD_MODERATOR', 'MODERATION'), ('HEAD_MODERATOR', 'TICKETS'),
    ('HEAD_MODERATOR', 'ALLIANCES'), ('HEAD_MODERATOR', 'COMMUNICATION'), ('HEAD_MODERATOR', 'SECURITY'), ('HEAD_MODERATOR', 'AUDIT'),
    ('DEVELOPER', 'DASHBOARD'), ('DEVELOPER', 'LIVE_VIEW'), ('DEVELOPER', 'CONTENT'), ('DEVELOPER', 'SYSTEM'), ('DEVELOPER', 'AUDIT');
-- Die beiden Stellen über dem Admin beginnen mit allem, was der Admin auf diesem Server zurzeit darf.
INSERT INTO role_permissions (role, permission)
SELECT r.role, p.permission FROM role_permissions p CROSS JOIN (VALUES ('HEAD_ADMIN'), ('DEPUTY_OWNER')) r (role) WHERE p.role = 'ADMIN';
INSERT INTO role_permissions (role, permission) VALUES ('HEAD_ADMIN', 'SYSTEM'), ('DEPUTY_OWNER', 'SYSTEM') ON CONFLICT DO NOTHING;
