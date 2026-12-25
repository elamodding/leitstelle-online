-- Teamränge neu geordnet: Jeder Bereich geht vom Einstieg bis zur Leitung, dem Support fehlte sie.
-- Wer schon einen Rang hat, behält ihn, eigene Namen und Farben bleiben.
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IN (
    'PLAYER', 'DESIGNER', 'CONTENT_EDITOR', 'CONTENT_LEAD', 'EVENT_MANAGER', 'COMMUNITY_MANAGER', 'TRIAL_SUPPORT', 'SUPPORT',
    'SENIOR_SUPPORT', 'HEAD_SUPPORT', 'TRIAL_MODERATOR', 'MODERATOR', 'SENIOR_MODERATOR', 'HEAD_MODERATOR', 'DEVELOPER', 'ADMIN',
    'HEAD_ADMIN', 'DEPUTY_OWNER', 'OWNER'));

INSERT INTO role_permissions (role, permission) VALUES
    ('HEAD_SUPPORT', 'DASHBOARD'), ('HEAD_SUPPORT', 'LIVE_VIEW'), ('HEAD_SUPPORT', 'PLAYERS_VIEW'), ('HEAD_SUPPORT', 'PLAYERS_ACCOUNT'),
    ('HEAD_SUPPORT', 'TICKETS'), ('HEAD_SUPPORT', 'MODERATION'), ('HEAD_SUPPORT', 'ALLIANCES');

-- Lücken in den Stufen schließen, aber nur, wo noch die ausgelieferten Rechte stehen. Eigene Einstellungen bleiben.
WITH shipped (role, rights, extra) AS (VALUES
    ('TRIAL_SUPPORT', ARRAY['TICKETS'], ARRAY['DASHBOARD', 'PLAYERS_VIEW']),
    ('MODERATOR', ARRAY['DASHBOARD', 'LIVE_VIEW', 'MODERATION', 'PLAYERS_ACCOUNT', 'PLAYERS_VIEW'], ARRAY['TICKETS']),
    ('SENIOR_MODERATOR', ARRAY['DASHBOARD', 'LIVE_VIEW', 'MODERATION', 'PLAYERS_ACCOUNT', 'PLAYERS_VIEW', 'TICKETS'], ARRAY['ALLIANCES'])),
same AS (
    SELECT s.* FROM shipped s
    WHERE s.rights = (SELECT array_agg(p.permission ORDER BY p.permission COLLATE "C") FROM role_permissions p WHERE p.role = s.role))
INSERT INTO role_permissions (role, permission) SELECT role, unnest(extra) FROM same;

-- Discord sortiert und benennt die Rollen der Teamränge mit dem nächsten Abgleich neu.
UPDATE discord_links SET level = NULL;
