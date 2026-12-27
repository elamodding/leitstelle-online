-- Fahrzeuge fahren jetzt an, bremsen und rollen aus. Damit Fahrten dadurch nicht länger werden, sind die Vorgaben etwas großzügiger.
-- Eigene Werte des Teams bleiben.
UPDATE game_settings g SET value_json = n.new FROM (VALUES
    ('routing.emergencyFactor', '1.3'::jsonb, '1.5'::jsonb),
    ('traffic.redLightShare', '40', '30'),
    ('traffic.redLightSeconds', '45', '30'),
    ('weather.slowdown', '0.25', '0.2')) AS n(key, old, new)
WHERE g.key = n.key AND g.value_json = n.old;
