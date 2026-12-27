-- Grundlagen für die Statistikseite im Admin-Bereich.

-- Wie viele Minuten ein Spieler an einem Tag (deutsche Zeit) verbunden war.
CREATE TABLE player_days (
    user_id bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    day     date   NOT NULL,
    minutes int    NOT NULL,
    PRIMARY KEY (user_id, day)
);
CREATE INDEX player_days_day_ix ON player_days (day);

-- Für die Zeit davor ist nur bekannt, an welchen Tagen jemand da war: angemeldet oder selbst alarmiert.
INSERT INTO player_days (user_id, day, minutes)
SELECT user_id, day, 0 FROM (
    SELECT l.user_id, (l.created_at AT TIME ZONE 'Europe/Berlin')::date AS day FROM login_log l WHERE l.kind IN ('REGISTER', 'LOGIN') AND l.user_id IS NOT NULL
    UNION
    SELECT v.user_id, (v.alarmed_at AT TIME ZONE 'Europe/Berlin')::date FROM mission_vehicles v JOIN missions m ON m.id = v.mission_id WHERE m.dispatched_at IS NULL
        AND v.alarmed_at > now() - interval '90 days'
) x WHERE x.user_id IN (SELECT id FROM users) AND day IS NOT NULL
ON CONFLICT DO NOTHING;

-- Anfragen an den Server zwischen zwei Messungen.
ALTER TABLE stats_samples ADD COLUMN requests bigint, ADD COLUMN errors bigint, ADD COLUMN millis bigint;

CREATE INDEX transactions_created_ix ON transactions (created_at);
CREATE INDEX missions_ended_ix ON missions (finished_at) WHERE state <> 'OPEN';

INSERT INTO role_permissions (role, permission)
SELECT DISTINCT role, 'STATISTICS' FROM role_permissions WHERE permission = 'ECONOMY'
ON CONFLICT DO NOTHING;
