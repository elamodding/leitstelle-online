-- Alter, Dienstzeit und Einsätze des Personals. Das Alter wächst mit den Tagen im Spiel, der Dienstgrad mit den Einsätzen.
ALTER TABLE personnel
    ADD COLUMN start_age integer NOT NULL DEFAULT (18 + floor(random() * 18))::integer,
    ADD COLUMN hired_at  timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN missions  integer NOT NULL DEFAULT 0;
-- Wer schon da ist, hat verschiedene Alter, damit nicht alle auf einmal in den Ruhestand gehen.
UPDATE personnel SET start_age = 20 + floor(random() * 26)::integer;
