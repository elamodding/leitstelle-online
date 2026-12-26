-- Am Einsatzort arbeiten alle gleich schnell, nur Booster ändern das. Laufende Arbeiten stellen sich gleich nach dem Start um.
INSERT INTO jobs (type, ref_id, run_at) SELECT 'mission.pace', id, now() FROM users WHERE work_tempo <> 1;
ALTER TABLE users DROP COLUMN work_tempo;
DELETE FROM game_settings WHERE key = 'game.maxWorkSpeed';
