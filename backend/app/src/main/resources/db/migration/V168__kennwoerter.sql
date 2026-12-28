-- Kennwörter nach Ort: Bereich → Liste aus Ort, Kennwort und Lage. Die Werte liefert der Startbestand.
ALTER TABLE callsign_schemes ADD COLUMN words_json jsonb NOT NULL DEFAULT '{}';

-- Echte Kennwörter statt der allgemeinen. Vom Team geänderte Muster bleiben. Ohne Land gilt die Zeile überall.
UPDATE callsign_schemes s SET patterns_json = s.patterns_json || n.fresh FROM (
    SELECT c.key, jsonb_object_agg(v.org, v.fresh) AS fresh FROM callsign_schemes c JOIN (VALUES
        (NULL, 'police', 'Polizei {ort} {wache}/{kennung}-{nr}', '{kennwort} {wache}/{kennung}-{nr}'),
        (NULL, 'highway-police', '', '{kennwort} {wache}/{kennung}-{nr}'),
        (NULL, 'federal-police', 'Bundespolizei {ort} {wache}/{kennung}-{nr}', '{kennwort} {wache}/{kennung}-{nr}'),
        (NULL, 'customs', 'Zoll {ort} {wache}/{kennung}-{nr}', '{kennwort} {wache}/{kennung}-{nr}'),
        (NULL, 'air', 'Christoph {ort} {nr}', '{kennwort}{folge}'),
        (NULL, 'federal-air', 'Bundespolizeihubschrauber {ort} {nr}', 'Pirol {nr}'),
        ('BB BE BW HB HE HH MV NI NW RP SH SL SN ST TH', 'water', 'Wasserrettung {ort} {wache}/{kennung}-{nr}', 'Pelikan {ort} {wache}/{kennung}-{nr}'),
        (NULL, 'mountain', 'Bergrettung {ort} {wache}/{kennung}-{nr}', 'Bergwacht {ort} {wache}/{kennung}-{nr}'),
        (NULL, 'sea', 'Seenotrettung {ort} {wache}/{kennung}-{nr}', 'Triton {ort} {wache}/{kennung}-{nr}'),
        (NULL, 'care', 'Krisenintervention {ort} {wache}/{kennung}-{nr}', 'Rafael {ort} {wache}/{kennung}-{nr}'),
        (NULL, 'military-police', 'Feldjäger {ort} {wache}/{kennung}-{nr}', 'Aurora {ort} {wache}/{kennung}-{nr}'),
        ('BB', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Adebar {nr}'),
        ('BB', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Biber {ort} {wache}/{kennung}-{nr}'),
        ('BE', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Wotan {nr}'),
        ('BE', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Nixe {ort} {wache}/{kennung}-{nr}'),
        ('BW', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Bussard {nr}'),
        ('BW', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Poseidon {ort} {wache}/{kennung}-{nr}'),
        ('BY', 'water', 'Wasserrettung {ort} {wache}/{kennung}-{nr}', 'Neptun {ort} {wache}/{kennung}-{nr}'),
        ('BY', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Edelweiß {nr}'),
        ('HB', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Wisura {ort} {wache}/{kennung}-{nr}'),
        ('HE', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Ibis {nr}'),
        ('HH', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Libelle {nr}'),
        ('HH', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Elbe {ort} {wache}/{kennung}-{nr}'),
        ('MV', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Merlin {nr}'),
        ('MV', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Warnow {ort} {wache}/{kennung}-{nr}'),
        ('NI', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Phönix {nr}'),
        ('NI', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Pamir {ort} {wache}/{kennung}-{nr}'),
        ('NW', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Hummel {nr}'),
        ('NW', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Wiking {ort} {wache}/{kennung}-{nr}'),
        ('RP', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Sperber {nr}'),
        ('RP', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Rheingold {ort} {wache}/{kennung}-{nr}'),
        ('SH', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Seewind {ort} {wache}/{kennung}-{nr}'),
        ('SL', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Monclair {ort} {wache}/{kennung}-{nr}'),
        ('SN', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Passat {nr}'),
        ('ST', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Ikarus {nr}'),
        ('ST', 'water-police', 'Wasserschutzpolizei {ort} {wache}/{kennung}-{nr}', 'Aqua {ort} {wache}/{kennung}-{nr}'),
        ('TH', 'police-air', 'Polizeihubschrauber {ort} {nr}', 'Habicht {nr}')
    ) AS v (lands, org, old, fresh) ON (v.lands IS NULL OR c.key = ANY (string_to_array(v.lands, ' ')))
        AND coalesce(c.patterns_json ->> v.org, v.old) = v.old
    GROUP BY c.key) n
WHERE n.key = s.key;

-- Die Autobahnpolizei hat eigene Kennwörter.
UPDATE vehicle_types SET capabilities_json = '{"callsign": "highway-police"}'::jsonb || capabilities_json WHERE key = 'fustw-ap';

-- Wer beim nächsten Start noch neue Namen bekommt.
CREATE TABLE callsign_renewals (user_id bigint PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE);
INSERT INTO callsign_renewals SELECT DISTINCT user_id FROM vehicles WHERE user_id IS NOT NULL;

-- Die Autobahnpolizei funkte bisher nach dem Muster der Polizei. Hat das Team es geändert, gilt es für beide weiter.
UPDATE callsign_schemes SET patterns_json = jsonb_set(patterns_json, '{highway-police}', patterns_json -> 'police') WHERE jsonb_exists(patterns_json, 'police');
