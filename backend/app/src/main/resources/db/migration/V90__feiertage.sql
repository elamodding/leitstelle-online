-- Feiertage und Jahreszeiten: Gestaltung, anklickbare Figuren und eigene Missionen. Ohne Zeile gilt der Auslieferungszustand des Spiels.
CREATE TABLE holiday_plans (
    holiday   text  PRIMARY KEY,
    plan_json jsonb NOT NULL
);

-- Als Zeitraum steht hier jetzt auch der Name eines Feiertags. So bleibt sein Stand erhalten, wenn ihn ein anderer unterbricht.
ALTER TABLE quest_rounds DROP CONSTRAINT quest_rounds_period_check;
-- Letzte gefangene Figur. Schneller, als sie auftauchen, kann niemand welche fangen.
ALTER TABLE quest_rounds ADD COLUMN caught_at timestamptz;
-- Ein vergangener Feiertag ist ausgezahlt, bleibt aber bis zum nächsten Jahr stehen. Verlängert ihn das Team, geht es damit weiter.
ALTER TABLE quest_rounds ADD COLUMN settled boolean NOT NULL DEFAULT false;

-- Weihnachten und Schnee stehen jetzt bei den Feiertagen.
DELETE FROM game_settings WHERE key IN ('web.christmas', 'web.snow', 'web.christmasExtraDays');
