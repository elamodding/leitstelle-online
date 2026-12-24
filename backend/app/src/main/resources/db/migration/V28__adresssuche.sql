-- Schreibweisen, die für die Adresssuche gleich sind: „Goethestr.“, „Goethe-Straße“ und „goethestrasse“.
CREATE FUNCTION street_key(name text) RETURNS text LANGUAGE sql IMMUTABLE PARALLEL SAFE AS $$
    SELECT regexp_replace(regexp_replace(replace(replace(replace(replace(lower(name), 'ß', 'ss'), 'ä', 'ae'), 'ö', 'oe'),
        'ü', 'ue'), 'str(\.|$|(?=[ -]))', 'strasse', 'g'), '[^a-z0-9]', '', 'g')
$$;

-- Alle Straßen mit ihren Hausnummern. Eine Zeile je Haus wären für Deutschland über 20 Millionen.
CREATE TABLE streets (
    id       bigserial PRIMARY KEY,
    key      text NOT NULL,
    name     text NOT NULL,
    postcode text NOT NULL,
    city     text NOT NULL,
    geom     geography(Point, 4326) NOT NULL,
    -- „Hausnummer,lat,lon“ mit Semikolon getrennt, Koordinaten in Hunderttausendstel Grad
    houses   text NOT NULL
);
CREATE INDEX streets_key_ix ON streets (key text_pattern_ops);

-- Das neue Kleineinsatzfahrzeug nimmt kleine Rollcontainer mit.
UPDATE equipment_types SET carriers_json = carriers_json || '["kef"]'
WHERE key IN ('rc-oel', 'rc-tierrettung', 'rc-unwetter') AND NOT carriers_json ? 'kef';
