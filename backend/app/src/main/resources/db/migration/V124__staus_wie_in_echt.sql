-- Staus nur noch auf Autobahnen und in Innenstädten. Was gerade noch woanders steht, verschwindet.
DELETE FROM traffic_events;
ALTER TABLE traffic_events ADD COLUMN motorway boolean NOT NULL DEFAULT false;
CREATE INDEX pois_motorway_ix ON pois (id) WHERE kind = 'MOTORWAY';
-- Häufiger als bisher, wenn das Team nichts anderes eingestellt hat
UPDATE game_settings SET value_json = '6' WHERE key = 'traffic.perHour' AND value_json = '1.5';
UPDATE game_settings SET value_json = '5' WHERE key = 'traffic.maxNearby' AND value_json = '3';
-- Wer Störungen über diese Zahl abgestellt hatte, will auch keine auf den Autobahnen
INSERT INTO game_settings (key, value_json) SELECT 'traffic.motorwayJams', '0' FROM game_settings WHERE key = 'traffic.perHour' AND value_json = '0'
ON CONFLICT (key) DO NOTHING;
