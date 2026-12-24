-- Kategorien für die Kaufübersicht. Neue Fahrzeuge, Funktionen und Einsätze legt der SeedLoader an.
UPDATE vehicle_types t SET capabilities_json = jsonb_build_object('category', n.category) || t.capabilities_json
FROM (VALUES
    ('tsf-w', 'Löschfahrzeuge'),
    ('lf-20', 'Löschfahrzeuge'),
    ('hlf-20', 'Löschfahrzeuge'),
    ('tsf', 'Löschfahrzeuge'),
    ('klf', 'Löschfahrzeuge'),
    ('mlf', 'Löschfahrzeuge'),
    ('lf-8-6', 'Löschfahrzeuge'),
    ('lf-10', 'Löschfahrzeuge'),
    ('lf-16-12', 'Löschfahrzeuge'),
    ('lf-16-ts', 'Löschfahrzeuge'),
    ('lf-20-kats', 'Löschfahrzeuge'),
    ('lf-24', 'Löschfahrzeuge'),
    ('hlf-10', 'Löschfahrzeuge'),
    ('tlf-2000', 'Tanklöschfahrzeuge'),
    ('tlf-3000', 'Tanklöschfahrzeuge'),
    ('tlf-4000', 'Tanklöschfahrzeuge'),
    ('tlf-16-25', 'Tanklöschfahrzeuge'),
    ('tlf-24-50', 'Tanklöschfahrzeuge'),
    ('dlk-23', 'Hubrettungsfahrzeuge'),
    ('elw-1', 'Führungs- und Mannschaftsfahrzeuge'),
    ('elw-2', 'Führungs- und Mannschaftsfahrzeuge'),
    ('gw-gefahrgut', 'Gerätewagen'),
    ('gw-hoehenrettung', 'Gerätewagen'),
    ('gw-taucher', 'Gerätewagen'),
    ('rw', 'Rüst- und Kranfahrzeuge'),
    ('gw-hochwasser', 'Gerätewagen')
) AS n (key, category) WHERE t.key = n.key;

-- Kleinerer Einsatzradius. Ein selbst eingestellter Wert bleibt.
UPDATE game_settings SET value_json = '3000' WHERE key = 'missions.radiusMeters' AND value_json = '6000';
