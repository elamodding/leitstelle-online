-- Funkrufnamen des THW nach der Funk-Rufnamen-Regelung (Stand 12.10.2021): Teileinheit und Fahrzeugkennung, getrennt
-- durch einen Schrägstrich. Mehrere Kennungen eines Typs werden der Reihe nach vergeben. Selbst geänderte bleiben.
UPDATE vehicle_types t SET radio_code = n.fresh FROM (VALUES
    ('gkw', '51', '22/51, 23/51, 27/51, 72/51'),
    ('mzgw', '44', '24/55, 28/55, 73/55'),
    ('mtw-tz', '22', '21/10, 26/10, 71/10'),
    ('lkw-pumpe', '64', '48/43'),
    ('lkw-raeumgeraet', '73', '41/72'),
    ('nea-50', '86', '24/43, 28/43, 73/43'),
    ('mzgw-pumpe', '45', '47/55'),
    ('mtw-ov', '21', '86/25, 86/26, 86/27, 86/28'),
    ('lkw-k9', '75', '41/62, 42/62, 43/62'),
    ('mlw-5', '34', '41/35, 42/35, 43/35'),
    ('tauchkraftwagen', '38', '79/56'),
    ('lkw-7-lkr', '62', '36/44, 37/44'),
    ('mtw-ortung', '26', '44/25, 45/25, 46/25'),
    ('mlw-4', '33', '47/34, 48/34, 49/34'),
    ('lkw-7-lbw-wp', '63', '47/43, 49/43'),
    ('mzgw-sb', '46', '38/55, 39/55'),
    ('lkw-7-lbw-e', '63', '32/43'),
    ('mtw-ul', '27', '76/25, 76/26, 76/27, 76/28'),
    ('fuekw-thw', '11', '16/11'),
    ('fuekomkw', '12', '17/12'),
    ('fmkw', '13', '18/13, 19/13'),
    ('mtw-fk', '24', '19/25, 19/26, 18/25, 18/26'),
    ('mtw-logv', '25', '64/25, 64/26, 64/27, 64/28'),
    ('lkw-7-lbw-logv', '63', '64/43'),
    ('mzgw-brb', '47', '54/55'),
    ('mobilkran', '76', '54/47')) AS n (key, old, fresh)
WHERE t.key = n.key AND t.radio_code = n.old;
UPDATE callsign_schemes SET patterns_json = patterns_json || '{"thw": "Heros {ort} {ov}{kennung}"}'
WHERE patterns_json ->> 'thw' = 'Heros {ort} {wache}/{kennung}-{nr}';

-- Nummer des Ortsverbands an seinem Ort, gezählt über alle Spieler. Wird mit dem ersten Fahrzeug vergeben. Ortsverbände aus
-- älteren Versionen bekommen sie beim nächsten Start, zusammen mit den neuen Funkrufnamen ihrer Fahrzeuge.
ALTER TABLE buildings ADD COLUMN radio_number int;
