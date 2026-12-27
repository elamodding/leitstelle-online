-- Bisher musste man ein Soundpack nach dem Anlegen oder Übernehmen noch von Hand auswählen, was viele übersehen haben.
-- Wer ein Pack mit Tönen hat, aber keines gewählt, hört ab jetzt das neueste davon.
INSERT INTO user_sounds (user_id, pack_id)
SELECT DISTINCT ON (x.user_id) x.user_id, x.pack_id FROM (
    SELECT p.user_id, p.id AS pack_id, p.updated_at AS at, p.content_json FROM sound_packs p WHERE p.state = 'OWN'
    UNION ALL
    SELECT a.user_id, p.id, a.created_at, p.content_json FROM sound_adoptions a JOIN sound_packs p ON p.id = a.pack_id WHERE p.state = 'APPROVED'
) x
WHERE x.content_json -> 'sounds' <> '{}'::jsonb OR x.content_json -> 'horns' <> '{}'::jsonb
ORDER BY x.user_id, x.at DESC, x.pack_id DESC
ON CONFLICT (user_id) DO UPDATE SET pack_id = excluded.pack_id WHERE user_sounds.pack_id IS NULL;
