-- Wasser-, Berg- und Seenotrettung, SEG und Gelände für ihre Einsätze.

-- Ufer (WATER), Berge und Felsen (MOUNTAIN) und Meeresküste (COAST) aus OpenStreetMap (vom Installer importiert).
CREATE TABLE terrain (
    id   bigserial PRIMARY KEY,
    kind text NOT NULL,
    name text NOT NULL,
    geom geography(Point, 4326) NOT NULL
);
CREATE INDEX terrain_geom_ix ON terrain USING gist (geom);

-- Funkrufnamen der neuen Organisationen. Bereits angepasste Muster bleiben erhalten.
UPDATE callsign_schemes SET patterns_json = '{
    "seg": "Katastrophenschutz {ort} {wache}/{kennung}-{nr}",
    "water": "Wasserrettung {ort} {wache}/{kennung}-{nr}",
    "mountain": "Bergrettung {ort} {wache}/{kennung}-{nr}",
    "sea": "Seenotrettung {ort} {wache}/{kennung}-{nr}",
    "air": "Rettungshubschrauber {ort} {nr}",
    "police-air": "Polizeihubschrauber {ort} {nr}"}'::jsonb || patterns_json;
