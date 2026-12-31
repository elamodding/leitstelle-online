-- Rechte des Teams feiner aufgeteilt: Die bisherigen Namen stehen jetzt meist nur noch für das Ansehen.
-- Jeder Rang bekommt alles, was in seinen bisherigen Rechten steckte, es ändert sich also für niemanden etwas.
INSERT INTO role_permissions (role, permission)
SELECT p.role, n.right_new
FROM role_permissions p
JOIN (VALUES
    ('LIVE_CONTROL', 'LIVE_CREATE'), ('LIVE_CONTROL', 'LIVE_FINISH'), ('LIVE_CONTROL', 'LIVE_VEHICLES'), ('LIVE_CONTROL', 'LIVE_STAGING'),
    ('PLAYERS_ACCOUNT', 'PLAYERS_MESSAGE'),
    ('PLAYERS_MONEY', 'PLAYERS_RANK'),
    ('ALLIANCES', 'ALLIANCES_EDIT'), ('ALLIANCES', 'ALLIANCES_MEMBERS'), ('ALLIANCES', 'ALLIANCES_MONEY'), ('ALLIANCES', 'ALLIANCES_DELETE'),
    ('MODERATION', 'MODERATION_REPORTS'), ('MODERATION', 'MODERATION_REVIEW'), ('MODERATION', 'MODERATION_WORDS'),
    ('TICKETS', 'TICKETS_ANSWER'),
    ('APPLICATIONS', 'APPLICATIONS_DECIDE'), ('APPLICATIONS', 'APPLICATIONS_FORM'),
    ('COMMUNICATION', 'COMMUNICATION_ANNOUNCE'), ('COMMUNICATION', 'COMMUNICATION_MESSAGES'), ('COMMUNICATION', 'COMMUNICATION_NEWS'),
    ('COMMUNICATION', 'COMMUNICATION_NEWSLETTER'), ('COMMUNICATION', 'COMMUNICATION_FORUM'), ('COMMUNICATION', 'COMMUNICATION_WIKI'),
    ('CONTENT', 'CONTENT_EDIT'), ('CONTENT', 'CONTENT_TEXTS'), ('CONTENT', 'CONTENT_VIDEOS'), ('CONTENT', 'CONTENT_SCHOOLS'),
    ('EVENTS', 'EVENTS_EDIT'),
    ('ECONOMY', 'ECONOMY_EDIT'), ('ECONOMY', 'RANKS_EDIT'),
    ('BOOSTERS', 'BOOSTERS_GIVE'), ('BOOSTERS', 'BOOSTERS_EDIT'),
    ('CREATORS', 'CREATORS_EDIT'),
    ('SECURITY', 'SECURITY_BLOCK'),
    ('SYSTEM', 'SYSTEM_SETTINGS'), ('SYSTEM', 'SYSTEM_MAINTENANCE'), ('SYSTEM', 'SYSTEM_JOBS'), ('SYSTEM', 'SYSTEM_BACKUP')
) AS n (right_old, right_new) ON n.right_old = p.permission
ON CONFLICT DO NOTHING;

-- Die Antwortvorlagen stehen auf der Seite „Tickets“, ändern konnte sie bisher, wer auch Inhalte bearbeiten durfte.
INSERT INTO role_permissions (role, permission)
SELECT p.role, 'TICKETS_TEMPLATES' FROM role_permissions p JOIN role_permissions t ON t.role = p.role AND t.permission = 'TICKETS'
WHERE p.permission = 'CONTENT'
ON CONFLICT DO NOTHING;
