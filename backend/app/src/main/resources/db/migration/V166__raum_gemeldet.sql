-- Räume, die beim Update schon offen sind, kündigt der Bot nicht nachträglich an.
INSERT INTO discord_posts (kind, ref)
SELECT 'staging-open', 'area:' || id FROM staging_areas WHERE user_id IS NULL AND opens_at <= now()
ON CONFLICT DO NOTHING;
