-- Funkkennungen je Bundesland: Schlüssel des Fahrzeugtyps → Kennzahl oder Kurzname. Die Werte liefert der Startbestand.
ALTER TABLE callsign_schemes ADD COLUMN codes_json jsonb NOT NULL DEFAULT '{}';

-- Vom Spieler selbst vergebene Funkrufnamen bleiben beim Neuvergeben stehen. NULL heißt: aus der Zeit davor, noch nicht geprüft.
ALTER TABLE vehicles ADD COLUMN callsign_own boolean;
ALTER TABLE vehicles ALTER COLUMN callsign_own SET DEFAULT false;

-- Aufbau nach den Regeln der Länder. Vom Team geänderte Muster bleiben.
UPDATE callsign_schemes s SET patterns_json = jsonb_set(s.patterns_json, ARRAY[n.org], to_jsonb(n.fresh)) FROM (VALUES
    ('BB', 'fire', 'Florian {ort} {wache:2}/{kennung}-{nr}', 'Florian {ort} {wache:2}/{kennung}-{nr:2}'),
    ('BE', 'fire', 'Florian {ort} {wache:2} {typ} {nr}', 'Florian {ort} {typ} {wache:2}00/{nr}'),
    ('BY', 'fire', 'Florian {ort} {wache}/{kennung}/{nr}', 'Florian {ort} {kennung}/{nr}'),
    ('HB', 'fire', 'Florian {ort} {wache:2}/{kennung}-{nr}', 'Florian {ort} {wache:2}/{kennung}-{nr:2}'),
    ('HE', 'fire', 'Florian {ort} {wache}/{kennung}-{nr}', 'Florian {ort} {wache}-{kennung}-{nr}'),
    ('HH', 'fire', 'Florian {ort} {wache:2} {typ} {nr}', 'Florian {ort} {wache} {typ} {nr}'),
    ('MV', 'fire', 'Florian {ort} {wache:2}/{kennung}-{nr:2}', 'Florian {ort} {wache:2}-{kennung}-{nr:2}'),
    ('RP', 'fire', 'Florian {ort} {wache}/{kennung}-{nr}', 'Florian {ort} {wache:2}/{kennung}-{nr}'),
    ('SL', 'fire', 'Florian {ort} {wache}/{kennung}-{nr}', 'Florian {ort} {wache}-{kennung}-{nr}'),
    ('SN', 'fire', 'Florian {ort} {wache:2}/{kennung}-{nr}', 'Florian {ort} {wache:2}/{kennung}-{nr:2}'),
    ('TH', 'fire', 'Florian {ort} {wache:2}/{kennung}-{nr}', 'Florian {ort} {wache:2}/{kennung}-{nr:2}')
) AS n (land, org, old, fresh)
WHERE s.key = n.land AND s.patterns_json ->> n.org = n.old;

UPDATE callsign_schemes s SET patterns_json = jsonb_set(s.patterns_json, ARRAY[n.org], to_jsonb(n.fresh)) FROM (VALUES
    ('BB', 'ems', 'Rettung {ort} {wache:2}/{kennung}-{nr}', 'Rettung {ort} {wache:2}/{kennung}-{nr:2}'),
    ('BE', 'ems', 'Rettung {ort} {wache:2} {typ} {nr}', 'Rettung {ort} {typ} {wache:2}00/{nr}'),
    ('BY', 'ems', 'Rettung {ort} {wache}/{kennung}/{nr}', 'Rettung {ort} {kennung}/{nr}'),
    ('HB', 'ems', 'Rettung {ort} {wache:2}/{kennung}-{nr}', 'Rettung {ort} {wache:2}/{kennung}-{nr:2}'),
    ('HE', 'ems', 'Rettung {ort} {wache}/{kennung}-{nr}', 'Rettung {ort} {wache}-{kennung}-{nr}'),
    ('HH', 'ems', 'Rettung {ort} {wache:2} {typ} {nr}', 'Rettung {ort} {wache} {typ} {nr}'),
    ('MV', 'ems', 'Rettung {ort} {wache:2}/{kennung}-{nr:2}', 'Rettung {ort} {wache:2}-{kennung}-{nr:2}'),
    ('RP', 'ems', 'Rettung {ort} {wache}/{kennung}-{nr}', 'Rettung {ort} {wache:2}/{kennung}-{nr}'),
    ('SL', 'ems', 'Rettung {ort} {wache}/{kennung}-{nr}', 'Rettung {ort} {wache}-{kennung}-{nr}'),
    ('SN', 'ems', 'Rettung {ort} {wache:2}/{kennung}-{nr}', 'Rettung {ort} {wache:2}/{kennung}-{nr:2}'),
    ('TH', 'ems', 'Rettung {ort} {wache:2}/{kennung}-{nr}', 'Rettung {ort} {wache:2}/{kennung}-{nr:2}')
) AS n (land, org, old, fresh)
WHERE s.key = n.land AND s.patterns_json ->> n.org = n.old;

UPDATE callsign_schemes s SET patterns_json = jsonb_set(s.patterns_json, ARRAY[n.org], to_jsonb(n.fresh)) FROM (VALUES
    ('BB', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}/{kennung}-{nr:2}'),
    ('BE', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {typ} {wache:2}00/{nr}'),
    ('BY', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {kennung}/{nr}'),
    ('HB', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}/{kennung}-{nr:2}'),
    ('HE', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache}-{kennung}-{nr}'),
    ('HH', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache} {typ} {nr}'),
    ('MV', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}-{kennung}-{nr:2}'),
    ('NI', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}-{kennung}-{nr}'),
    ('NW', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache} {typ} {nr}'),
    ('RP', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}/{kennung}-{nr}'),
    ('SH', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}-{kennung}-{nr:2}'),
    ('SL', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache}-{kennung}-{nr}'),
    ('SN', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}/{kennung}-{nr:2}'),
    ('ST', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}/{kennung}-{nr:2}'),
    ('TH', 'seg', 'Katastrophenschutz {ort} {wache}/{kennung}-{nr}', 'Katastrophenschutz {ort} {wache:2}/{kennung}-{nr:2}')
) AS n (land, org, old, fresh)
WHERE s.key = n.land AND s.patterns_json ->> n.org = n.old;

UPDATE callsign_schemes s SET patterns_json = jsonb_set(s.patterns_json, ARRAY[n.org], to_jsonb(n.fresh)) FROM (VALUES
    ('BB', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('BE', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('BW', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('BY', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('HB', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('HE', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('HH', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('MV', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('NI', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('NW', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('RP', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('SH', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('SL', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('SN', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('ST', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}'),
    ('TH', 'air', 'Rettungshubschrauber {ort} {nr}', 'Christoph {ort} {nr}')
) AS n (land, org, old, fresh)
WHERE s.key = n.land AND s.patterns_json ->> n.org = n.old;
