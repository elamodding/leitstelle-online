-- Seit wann für diese geplante Lage zum Sammeln aufgerufen ist. Hängt an der Lage, denn ein Raum kann mehreren dienen.
ALTER TABLE staging_links ADD COLUMN announced_at timestamptz;

-- Auch schon geplante Lagen rufen noch auf, sofort oder sobald ihre Vorlaufzeit beginnt.
INSERT INTO jobs (type, ref_id, run_at)
SELECT 'staging.announce', d.id, greatest(now(), d.run_at - make_interval(hours => h.hours))
FROM staging_links l JOIN deployments d ON d.id = l.deployment_id
    CROSS JOIN (SELECT coalesce((SELECT value_json::text::numeric::int FROM game_settings WHERE key = 'global.stagingHours'), 12) AS hours) h
WHERE l.mission_id IS NULL AND d.state = 'PLANNED' AND d.run_at > now() AND h.hours > 0;

-- Hat der Bot einen eigens für die Lage eingerichteten Raum schon gemeldet, meldet er ihn nicht noch einmal. Für spätere Lagen
-- im selben Raum, der dann schon vor ihrer Vorlaufzeit offen war, ruft er noch auf.
INSERT INTO discord_posts (kind, ref)
SELECT 'staging-open', 'lage:' || d.id
FROM staging_links l JOIN staging_areas s ON s.id = l.staging_id JOIN deployments d ON d.id = l.deployment_id
    CROSS JOIN (SELECT coalesce((SELECT value_json::text::numeric::int FROM game_settings WHERE key = 'global.stagingHours'), 12) AS hours) h
WHERE l.mission_id IS NULL AND d.state = 'PLANNED' AND NOT s.keep AND s.opens_at <= now()
    AND s.opens_at >= d.run_at - make_interval(hours => h.hours) - interval '1 minute'
    AND EXISTS (SELECT 1 FROM discord_posts p WHERE p.kind = 'staging-open' AND p.ref = 'area:' || s.id)
ON CONFLICT DO NOTHING;
