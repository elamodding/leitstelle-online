-- Mehr Stufen für die Häufigkeit neuer Einsätze, dazu ein eigenes Arbeitstempo und zwei Bremsen.
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_game_speed_check;
ALTER TABLE users ALTER COLUMN game_speed TYPE double precision;
ALTER TABLE users ALTER COLUMN game_speed SET DEFAULT 1;
ALTER TABLE users ADD CONSTRAINT users_game_speed_check CHECK (game_speed BETWEEN 0 AND 10);
ALTER TABLE users ADD COLUMN work_tempo double precision NOT NULL DEFAULT 1 CHECK (work_tempo BETWEEN 0.25 AND 10);
-- 0 = keine Grenze
ALTER TABLE users ADD COLUMN max_waiting int NOT NULL DEFAULT 0 CHECK (max_waiting >= 0);
ALTER TABLE users ADD COLUMN pause_away boolean NOT NULL DEFAULT false;

-- Bisher war 2 der Höchstwert. Wer ihn gesenkt hat, behält seine Grenze.
UPDATE game_settings SET value_json = '5' WHERE key = 'game.maxSpeed' AND value_json = '2';
