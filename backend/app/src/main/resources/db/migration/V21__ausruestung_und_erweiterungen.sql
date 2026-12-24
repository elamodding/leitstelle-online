-- Anhänger, Abrollbehälter und Rollcontainer: Sie gehören einer Wache und werden auf passende Fahrzeuge verladen.
CREATE TABLE equipment_types (
    id                          bigserial PRIMARY KEY,
    key                         text    NOT NULL UNIQUE,
    name                        text    NOT NULL,
    short_name                  text    NOT NULL,
    kind                        text    NOT NULL CHECK (kind IN ('TRAILER', 'CONTAINER', 'MODULE')),
    cost                        bigint  NOT NULL CHECK (cost >= 0),
    size                        int     NOT NULL DEFAULT 0 CHECK (size >= 0),
    carriers_json               jsonb   NOT NULL,
    capabilities_json           jsonb   NOT NULL,
    min_crew                    int     NOT NULL DEFAULT 0 CHECK (min_crew >= 0),
    required_trainings_json     jsonb   NOT NULL DEFAULT '[]',
    allowed_building_types_json jsonb   NOT NULL,
    active                      boolean NOT NULL DEFAULT true
);

CREATE TABLE equipment (
    id          bigserial PRIMARY KEY,
    user_id     bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    building_id bigint NOT NULL REFERENCES buildings ON DELETE CASCADE,
    type_id     bigint NOT NULL REFERENCES equipment_types,
    vehicle_id  bigint REFERENCES vehicles ON DELETE SET NULL,
    bought_in   bigint
);
CREATE INDEX equipment_building_ix ON equipment (building_id);
CREATE INDEX equipment_vehicle_ix ON equipment (vehicle_id);
CREATE INDEX equipment_user_ix ON equipment (user_id);
CREATE INDEX equipment_type_ix ON equipment (type_id);

-- Erweiterung, auf deren Einsätze sich eine Wache beschränkt.
ALTER TABLE buildings ADD COLUMN specialization text;

-- Der bisherige GW-L2 brachte die Wasserversorgung mit. Er behält sie unter eigenem Namen, den schlichten GW-L2 legt
-- der SeedLoader neu an.
UPDATE vehicle_types SET key = 'gw-l2-wasser',
    short_name = CASE WHEN short_name = 'GW-L2' THEN 'GW-L2-Wasser' ELSE short_name END
WHERE key = 'gw-l2' AND NOT EXISTS (SELECT 1 FROM vehicle_types WHERE key = 'gw-l2-wasser');
UPDATE content_versions SET key = 'gw-l2-wasser', data_json = jsonb_set(data_json, '{data,key}', '"gw-l2-wasser"')
WHERE kind = 'vehicle-types' AND key = 'gw-l2' AND NOT EXISTS (SELECT 1 FROM vehicle_types WHERE key = 'gw-l2');
UPDATE aao_presets SET requirements_json = (
    SELECT jsonb_agg(CASE WHEN i.item ->> 'kind' = 'type' AND i.item ->> 'key' = 'gw-l2'
                          THEN jsonb_set(i.item, '{key}', '"gw-l2-wasser"') ELSE i.item END ORDER BY i.n)
    FROM jsonb_array_elements(requirements_json) WITH ORDINALITY AS i (item, n))
WHERE requirements_json @> '[{"kind": "type", "key": "gw-l2"}]';

-- Feste Gespanne aus Wechsellader und Abrollbehälter gibt es nicht mehr zu kaufen. Vorhandene bleiben im Dienst.
UPDATE vehicle_types SET active = false WHERE key IN ('wlf-ruest', 'wlf-wasser', 'wlf-schaum', 'wlf-atemschutz', 'wlf-schlauch', 'wlf-oel', 'wlf-gefahrgut', 'wlf-dekon', 'wlf-hochwasser', 'wlf-logistik', 'wlf-einsatzleitung');

-- Neue Eigenschaften und Standorte vorhandener Fahrzeuge. Von Hand geänderte behalten Kategorie und Funktionen.
UPDATE vehicle_types t
SET capabilities_json = CASE WHEN EXISTS (SELECT 1 FROM content_versions v WHERE v.kind = 'vehicle-types' AND v.key = t.key)
                             THEN n.capabilities || t.capabilities_json ELSE t.capabilities_json || n.capabilities END,
    allowed_building_types_json = t.allowed_building_types_json
        || (SELECT coalesce(jsonb_agg(b), '[]') FROM jsonb_array_elements(n.buildings) b
            WHERE NOT t.allowed_building_types_json @> b)
FROM (VALUES
    ('tsf-w', '{"foam": 120, "order": 1005}'::jsonb, '[]'::jsonb),
    ('lf-20', '{"foam": 120, "order": 1003}'::jsonb, '[]'::jsonb),
    ('hlf-20', '{"foam": 120, "order": 1002}'::jsonb, '[]'::jsonb),
    ('tsf', '{"order": 1500}'::jsonb, '[]'::jsonb),
    ('klf', '{"foam": 120, "order": 1006}'::jsonb, '[]'::jsonb),
    ('mlf', '{"foam": 120, "order": 1007}'::jsonb, '[]'::jsonb),
    ('lf-8-6', '{"foam": 120, "order": 1008}'::jsonb, '[]'::jsonb),
    ('lf-10', '{"foam": 120, "order": 1004}'::jsonb, '[]'::jsonb),
    ('lf-16-12', '{"foam": 120, "order": 1504}'::jsonb, '[]'::jsonb),
    ('lf-16-ts', '{"foam": 120, "order": 1011}'::jsonb, '[]'::jsonb),
    ('lf-20-kats', '{"foam": 120, "order": 1505}'::jsonb, '[]'::jsonb),
    ('lf-24', '{"foam": 120, "order": 1506}'::jsonb, '[]'::jsonb),
    ('hlf-10', '{"foam": 120, "order": 1001}'::jsonb, '[]'::jsonb),
    ('tlf-2000', '{"foam": 120, "order": 2001}'::jsonb, '[]'::jsonb),
    ('tlf-3000', '{"foam": 120, "order": 2002}'::jsonb, '[]'::jsonb),
    ('tlf-4000', '{"foam": 500, "order": 2011}'::jsonb, '[]'::jsonb),
    ('tlf-16-25', '{"foam": 500, "order": 2006}'::jsonb, '[]'::jsonb),
    ('tlf-24-50', '{"foam": 500, "order": 2501}'::jsonb, '[]'::jsonb),
    ('dlk-23', '{"category": "Andere Fahrzeuge", "order": 4001}'::jsonb, '[]'::jsonb),
    ('elw-1', '{"category": "Andere Fahrzeuge", "order": 4002}'::jsonb, '[]'::jsonb),
    ('rtw', '{"category": "Rettungsdienst", "order": 5001}'::jsonb, '["feuerwache"]'::jsonb),
    ('nef', '{"category": "Rettungsdienst", "order": 5002}'::jsonb, '["feuerwache"]'::jsonb),
    ('ktw', '{"category": "Rettungsdienst", "order": 5003}'::jsonb, '["feuerwache"]'::jsonb),
    ('fustw', '{"order": 1}'::jsonb, '[]'::jsonb),
    ('elw-2', '{"category": "Andere Fahrzeuge", "order": 4009}'::jsonb, '[]'::jsonb),
    ('gw-gefahrgut', '{"category": "Andere Fahrzeuge", "order": 4007}'::jsonb, '[]'::jsonb),
    ('gw-hoehenrettung', '{"category": "Andere Fahrzeuge", "order": 4008}'::jsonb, '[]'::jsonb),
    ('gw-taucher', '{"category": "Wasserrettung", "order": 6001}'::jsonb, '[]'::jsonb),
    ('rw', '{"category": "Andere Fahrzeuge", "order": 4003}'::jsonb, '[]'::jsonb),
    ('itw', '{"category": "Rettungsdienst", "order": 5006}'::jsonb, '["feuerwache"]'::jsonb),
    ('kdow-orgl', '{"category": "Rettungsdienst", "order": 5008}'::jsonb, '["feuerwache"]'::jsonb),
    ('diensthundewagen', '{"order": 3}'::jsonb, '[]'::jsonb),
    ('gkw', '{"category": "Bergungsgruppe", "order": 2001}'::jsonb, '[]'::jsonb),
    ('mzgw', '{"category": "Fachgruppe Notversorgung", "order": 3001}'::jsonb, '[]'::jsonb),
    ('mtw-tz', '{"category": "Zugtrupp", "order": 1001}'::jsonb, '[]'::jsonb),
    ('lkw-pumpe', '{"category": "Fachgruppe Wasserschaden/Pumpen", "order": 8500}'::jsonb, '[]'::jsonb),
    ('lkw-raeumgeraet', '{"category": "Fachgruppe Räumen", "order": 5500}'::jsonb, '[]'::jsonb),
    ('nea-50', '{"category": "Fachgruppe Notversorgung", "order": 3500}'::jsonb, '[]'::jsonb),
    ('gw-wasserrettung', '{"category": "Wasserrettung", "order": 6002}'::jsonb, '["feuerwache"]'::jsonb),
    ('mzb-gespann', '{"category": "Wasserrettung", "order": 6502}'::jsonb, '["feuerwache"]'::jsonb),
    ('gw-tauchen', '{"category": "Wasserrettung", "order": 6500}'::jsonb, '["feuerwache"]'::jsonb),
    ('mtf-stroemung', '{"category": "Wasserrettung", "order": 6501}'::jsonb, '["feuerwache"]'::jsonb),
    ('gw-hochwasser', '{"category": "Andere Fahrzeuge", "order": 4513}'::jsonb, '[]'::jsonb),
    ('mzgw-pumpe', '{"category": "Fachgruppe Wasserschaden/Pumpen", "order": 8501}'::jsonb, '[]'::jsonb),
    ('lf-8', '{"order": 1501}'::jsonb, '[]'::jsonb),
    ('lf-10-6', '{"foam": 120, "order": 1010}'::jsonb, '[]'::jsonb),
    ('lf-10-kats', '{"foam": 120, "order": 1502}'::jsonb, '[]'::jsonb),
    ('lf-16', '{"order": 1503}'::jsonb, '[]'::jsonb),
    ('lf-20-16', '{"foam": 120, "order": 1009}'::jsonb, '[]'::jsonb),
    ('stlf-10-6', '{"foam": 120, "order": 1507}'::jsonb, '[]'::jsonb),
    ('stlf-20-25', '{"foam": 120, "order": 1508}'::jsonb, '[]'::jsonb),
    ('hlf-16', '{"foam": 120, "order": 1509}'::jsonb, '[]'::jsonb),
    ('ulf', '{"roles": ["LF", "SLM"], "category": "Sonderlöschmittel", "foam": 1500, "order": 15500}'::jsonb, '[]'::jsonb),
    ('tlf-8-18', '{"foam": 120, "order": 2004}'::jsonb, '[]'::jsonb),
    ('tlf-16-24', '{"foam": 120, "order": 2005}'::jsonb, '[]'::jsonb),
    ('tlf-16-45', '{"foam": 500, "order": 2007}'::jsonb, '[]'::jsonb),
    ('tlf-20-40', '{"foam": 120, "order": 2008}'::jsonb, '[]'::jsonb),
    ('tlf-20-40-sl', '{"foam": 750, "order": 2009}'::jsonb, '[]'::jsonb),
    ('tlf-24-48', '{"foam": 500, "order": 2500}'::jsonb, '[]'::jsonb),
    ('trotlf-16', '{"roles": ["LF", "SLM"], "foam": 750, "order": 2502}'::jsonb, '[]'::jsonb),
    ('tlf-wald', '{"roles": ["LF", "WALD"], "category": "Wald- und Vegetationsbrand", "waterBonus": 10, "order": 17500}'::jsonb, '[]'::jsonb),
    ('gtlf', '{"foam": 1500, "order": 2012}'::jsonb, '[]'::jsonb),
    ('dl-16-4', '{"category": "Andere Fahrzeuge", "order": 4500}'::jsonb, '[]'::jsonb),
    ('dlk-12', '{"category": "Andere Fahrzeuge", "order": 4501}'::jsonb, '[]'::jsonb),
    ('dlk-18', '{"category": "Andere Fahrzeuge", "order": 4502}'::jsonb, '[]'::jsonb),
    ('dl-30', '{"category": "Andere Fahrzeuge", "order": 4503}'::jsonb, '[]'::jsonb),
    ('tmb', '{"category": "Andere Fahrzeuge", "order": 4504}'::jsonb, '[]'::jsonb),
    ('hab', '{"category": "Andere Fahrzeuge", "order": 4505}'::jsonb, '[]'::jsonb),
    ('vrw', '{"category": "Andere Fahrzeuge", "order": 4506}'::jsonb, '[]'::jsonb),
    ('rw-1', '{"category": "Andere Fahrzeuge", "order": 4507}'::jsonb, '[]'::jsonb),
    ('rw-2', '{"category": "Andere Fahrzeuge", "order": 4508}'::jsonb, '[]'::jsonb),
    ('fwk', '{"category": "Andere Fahrzeuge", "order": 4013}'::jsonb, '[]'::jsonb),
    ('gw-oel', '{"category": "Andere Fahrzeuge", "order": 4005}'::jsonb, '[]'::jsonb),
    ('gw-atemschutz', '{"category": "Andere Fahrzeuge", "order": 4004}'::jsonb, '[]'::jsonb),
    ('gw-mess', '{"category": "Andere Fahrzeuge", "order": 4006}'::jsonb, '[]'::jsonb),
    ('gw-strahlenschutz', '{"category": "Andere Fahrzeuge", "order": 4511}'::jsonb, '[]'::jsonb),
    ('gw-dekon-p', '{"category": "Andere Fahrzeuge", "order": 4012}'::jsonb, '[]'::jsonb),
    ('gw-licht', '{"category": "Andere Fahrzeuge", "order": 4512}'::jsonb, '[]'::jsonb),
    ('gw-tier', '{"category": "Tierrettung", "order": 16001}'::jsonb, '[]'::jsonb),
    ('gw-l1', '{"category": "Logistik", "load": 20, "order": 9001}'::jsonb, '[]'::jsonb),
    ('gw-l2-wasser', '{"category": "Schlauchwagen", "waterBonus": 25, "load": 10, "order": 3001}'::jsonb, '[]'::jsonb),
    ('gw-nachschub', '{"category": "Logistik", "order": 9500}'::jsonb, '[]'::jsonb),
    ('lkw-fw', '{"category": "Logistik", "order": 9501}'::jsonb, '[]'::jsonb),
    ('sw-1000', '{"category": "Schlauchwagen", "waterBonus": 25, "order": 3002}'::jsonb, '[]'::jsonb),
    ('sw-2000', '{"category": "Schlauchwagen", "waterBonus": 25, "order": 3003}'::jsonb, '[]'::jsonb),
    ('sw-kats', '{"category": "Schlauchwagen", "waterBonus": 25, "order": 3005}'::jsonb, '[]'::jsonb),
    ('kdow', '{"category": "Andere Fahrzeuge", "order": 4509}'::jsonb, '[]'::jsonb),
    ('mtf', '{"category": "Andere Fahrzeuge", "order": 4010}'::jsonb, '[]'::jsonb),
    ('mzf', '{"category": "Andere Fahrzeuge", "order": 4510}'::jsonb, '[]'::jsonb)
) AS n (key, capabilities, buildings)
WHERE t.key = n.key;

-- Neue Erweiterungen hinter den vorhandenen.
UPDATE building_types t
SET extensions_json = t.extensions_json || (SELECT coalesce(jsonb_agg(e.item ORDER BY e.n), '[]')
    FROM jsonb_array_elements(n.extensions) WITH ORDINALITY AS e (item, n)
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) o WHERE o ->> 'key' = e.item ->> 'key'))
FROM (VALUES
    ('feuerwache', '[
        {"key": "rettungsdienst", "name": "Rettungsdienst", "cost": 100000, "minutes": 10080, "premium": 20, "unlocks": ["rtw", "nef", "ktw", "grtw", "naw", "itw", "kdow-lna", "kdow-orgl"], "countsAs": "rettungswache"},
        {"key": "wasserrettung", "name": "Wasserrettung", "cost": 400000, "minutes": 10080, "premium": 25, "unlocks": ["gw-wasserrettung", "gw-tauchen", "mtf-stroemung", "mzb-gespann", "anh-mzb", "ab-mzb", "rc-taucher"], "countsAs": "wasserrettungswache"},
        {"key": "flughafenfeuerwehr", "name": "Flughafenfeuerwehr", "cost": 300000, "minutes": 10080, "premium": 25, "unlocks": ["flf", "rettungstreppe"], "perBuildings": 10},
        {"key": "werkfeuerwehr", "name": "Werkfeuerwehr", "cost": 100000, "minutes": 10080, "premium": 20, "unlocks": ["gw-werkfeuerwehr", "ulf-loescharm", "tm-50", "turboloescher"]},
        {"key": "netzersatzanlage-50", "name": "Netzersatzanlage 50", "cost": 100000, "minutes": 7200, "premium": 20, "unlocks": ["anh-nea-50", "ab-nea-50"]},
        {"key": "netzersatzanlage-200", "name": "Netzersatzanlage 200", "cost": 150000, "minutes": 10080, "premium": 25, "requires": ["netzersatzanlage-50"], "unlocks": ["anh-nea-200", "ab-nea-200"], "bays": [{"count": 1, "types": ["anh-nea-200"]}]},
        {"key": "grossluefter", "name": "Großlüfter", "cost": 75000, "minutes": 7200, "premium": 15, "unlocks": ["gw-luefter", "anh-luefter", "ab-luefter"]},
        {"key": "drohneneinheit", "name": "Drohneneinheit", "cost": 150000, "minutes": 7200, "premium": 25, "unlocks": ["mtf-drohne", "elw-drohne", "elw-2-drohne", "rc-drohne"], "bays": [{"count": 1, "types": ["mtf-drohne", "elw-drohne", "elw-2-drohne"]}]},
        {"key": "verpflegungsdienst", "name": "Verpflegungsdienst", "cost": 200000, "minutes": 7200, "premium": 25, "unlocks": ["gw-verpflegung", "gw-kueche", "mtw-verpflegung", "anh-fkh", "ab-kueche"], "bays": [{"count": 2, "types": ["gw-verpflegung", "gw-kueche", "mtw-verpflegung", "anh-fkh"]}]},
        {"key": "bahnrettung", "name": "Bahnrettung", "cost": 125000, "minutes": 7200, "premium": 25, "unlocks": ["rw-schiene", "hlf-schiene", "ab-schiene", "rc-schiene"], "bays": [{"count": 1, "types": ["rw-schiene", "hlf-schiene"]}]},
        {"key": "tierrettung", "name": "Tierrettung", "cost": 100000, "minutes": 4320, "premium": 20, "unlocks": ["anh-tierrettung", "rc-tierrettung"], "bays": [{"count": 1, "types": ["gw-tier", "anh-tierrettung", "gw-l1", "gw-l2", "mtf-l", "lf-l", "ab-l", "gw-l2-wasser"]}]},
        {"key": "waldbrand", "name": "Wald- und Vegetationsbrandbekämpfung", "cost": 200000, "minutes": 7200, "premium": 25, "unlocks": ["tlf-3000-w", "tlf-5000-w", "gtlf-10000-w", "gw-waldbrand", "anh-waldbrand", "ab-waldbrand", "rc-waldbrand"], "bays": [{"count": 4, "types": ["tlf-3000-w", "tlf-5000-w", "gtlf-10000-w", "gw-waldbrand", "anh-waldbrand", "tlf-wald", "gw-l1", "gw-l2", "mtf-l", "lf-l", "wlf", "gw-l2-wasser"]}]},
        {"key": "abroll-stellplatz-1", "name": "Abrollbehälter-Stellplatz 1", "cost": 100000, "minutes": 10080, "premium": 20, "unlocks": ["wlf", "ab-ruest", "ab-atemschutz", "ab-oel", "ab-dekon-p", "ab-schlauch", "ab-gefahrgut", "ab-einsatzleitung", "ab-l", "ab-tank", "ab-loesch", "ab-sonderloeschmittel", "ab-wasser-schaum"], "bays": [{"count": 1, "types": ["wlf"]}, {"count": 3, "types": ["ab-ruest", "ab-atemschutz", "ab-oel", "ab-dekon-p", "ab-schlauch", "ab-mzb", "ab-gefahrgut", "ab-einsatzleitung", "ab-l", "ab-luefter", "ab-tank", "ab-loesch", "ab-kueche", "ab-schiene", "ab-sonderloeschmittel", "ab-wasser-schaum", "ab-nea-50", "ab-nea-200", "ab-waldbrand"]}]},
        {"key": "abroll-stellplatz-2", "name": "Abrollbehälter-Stellplatz 2", "cost": 100000, "minutes": 10080, "premium": 20, "unlocks": ["wlf", "ab-ruest", "ab-atemschutz", "ab-oel", "ab-dekon-p", "ab-schlauch", "ab-gefahrgut", "ab-einsatzleitung", "ab-l", "ab-tank", "ab-loesch", "ab-sonderloeschmittel", "ab-wasser-schaum"], "bays": [{"count": 1, "types": ["wlf"]}, {"count": 3, "types": ["ab-ruest", "ab-atemschutz", "ab-oel", "ab-dekon-p", "ab-schlauch", "ab-mzb", "ab-gefahrgut", "ab-einsatzleitung", "ab-l", "ab-luefter", "ab-tank", "ab-loesch", "ab-kueche", "ab-schiene", "ab-sonderloeschmittel", "ab-wasser-schaum", "ab-nea-50", "ab-nea-200", "ab-waldbrand"]}]},
        {"key": "anhaenger-stellplatz-1", "name": "Anhänger-Stellplatz 1", "cost": 75000, "minutes": 4320, "premium": 15, "bays": [{"count": 1, "types": ["anh-schlauch", "anh-mzb", "anh-nea-50", "anh-luefter", "anh-fkh", "anh-sonderloeschmittel", "anh-tierrettung", "anh-waldbrand"]}]},
        {"key": "anhaenger-stellplatz-2", "name": "Anhänger-Stellplatz 2", "cost": 75000, "minutes": 4320, "premium": 15, "bays": [{"count": 1, "types": ["anh-schlauch", "anh-mzb", "anh-nea-50", "anh-luefter", "anh-fkh", "anh-sonderloeschmittel", "anh-tierrettung", "anh-waldbrand"]}]},
        {"key": "lagerraum", "name": "Lagerraum", "cost": 25000, "minutes": 7200, "premium": 10, "storage": 40},
        {"key": "lagerraum-zusatz-1", "name": "Zusätzlicher Lagerraum 1", "cost": 50000, "minutes": 4320, "premium": 12, "storage": 30, "requires": ["lagerraum"]},
        {"key": "lagerraum-zusatz-2", "name": "Zusätzlicher Lagerraum 2", "cost": 50000, "minutes": 4320, "premium": 12, "storage": 30, "requires": ["lagerraum-zusatz-1"]},
        {"key": "spezialisierung-flughafenfeuerwehr", "name": "Flughafen-Spezialisierung", "cost": 50000, "minutes": 2880, "premium": 20, "requires": ["flughafenfeuerwehr"], "specialization": "flughafenfeuerwehr"},
        {"key": "spezialisierung-wasserrettung", "name": "Wasserrettung-Spezialisierung", "cost": 50000, "minutes": 2880, "premium": 20, "requires": ["wasserrettung"], "specialization": "wasserrettung"},
        {"key": "spezialisierung-werkfeuerwehr", "name": "Werkfeuerwehr-Spezialisierung", "cost": 50000, "minutes": 2880, "premium": 20, "requires": ["werkfeuerwehr"], "specialization": "werkfeuerwehr"}
    ]'::jsonb),
    ('polizeirevier', '[
        {"key": "zelle-1", "name": "Zelle 1", "cost": 25000, "minutes": 10080, "premium": 5, "cells": 1},
        {"key": "zelle-2", "name": "Zelle 2", "cost": 25000, "minutes": 10080, "premium": 5, "cells": 1},
        {"key": "gefangenenkraftwagen", "name": "Sonderfahrzeug: Gefangenenkraftwagen", "cost": 75000, "minutes": 4320, "premium": 15, "unlocks": ["gefkw"], "bays": [{"count": 1, "types": ["gefkw"]}]},
        {"key": "diensthundestaffel", "name": "Diensthundestaffel", "cost": 100000, "minutes": 7200, "premium": 10, "bays": [{"count": 1, "types": ["diensthundewagen"]}]},
        {"key": "kriminalpolizei", "name": "Kriminalpolizei", "cost": 100000, "minutes": 10080, "premium": 20, "unlocks": ["zivilstreife"]},
        {"key": "dienstgruppenleitung", "name": "Dienstgruppenleitung", "cost": 200000, "minutes": 10080, "premium": 25, "unlocks": ["fustw-dgl"], "bays": [{"count": 1, "types": ["fustw-dgl"]}]},
        {"key": "motorradstaffel", "name": "Motorradstaffel", "cost": 75000, "minutes": 2880, "premium": 15, "unlocks": ["motorrad"], "bays": [{"count": 2, "types": ["motorrad"]}]},
        {"key": "autobahnpolizei", "name": "Autobahnpolizei", "cost": 75000, "minutes": 2880, "premium": 15, "unlocks": ["fustw-ap"], "bays": [{"count": 2, "types": ["fustw-ap"]}]},
        {"key": "spezialisierung-autobahnpolizei", "name": "Autobahnpolizei-Spezialisierung", "cost": 50000, "minutes": 2880, "premium": 20, "requires": ["autobahnpolizei"], "specialization": "autobahnpolizei"}
    ]'::jsonb),
    ('thw-ortsverband', '[
        {"key": "tz1-notversorgung", "name": "1. Technischer Zug: Fachgruppe Notversorgung", "cost": 25000, "minutes": 10080, "premium": 5, "unlocks": ["thw-anh-nea-50"], "bays": [{"count": 1, "types": ["mzgw"]}, {"count": 1, "types": ["thw-anh-nea-50"]}]},
        {"key": "tz1-zugtrupp", "name": "1. Technischer Zug: Zugtrupp", "cost": 25000, "minutes": 10080, "premium": 5, "bays": [{"count": 1, "types": ["mtw-tz"]}]},
        {"key": "tz2-bergungsgruppe", "name": "2. Technischer Zug: Bergungsgruppe", "cost": 25000, "minutes": 4320, "premium": 5, "requires": ["tz1-notversorgung", "tz1-zugtrupp"], "bays": [{"count": 1, "types": ["gkw"]}]},
        {"key": "tz2-notversorgung", "name": "2. Technischer Zug: Fachgruppe Notversorgung", "cost": 25000, "minutes": 10080, "premium": 5, "requires": ["tz2-bergungsgruppe"], "unlocks": ["thw-anh-nea-50"], "bays": [{"count": 1, "types": ["mzgw"]}, {"count": 1, "types": ["thw-anh-nea-50"]}]},
        {"key": "tz2-zugtrupp", "name": "2. Technischer Zug: Zugtrupp", "cost": 25000, "minutes": 10080, "premium": 5, "requires": ["tz2-bergungsgruppe"], "bays": [{"count": 1, "types": ["mtw-tz"]}]},
        {"key": "fachgruppe-raeumen", "name": "Fachgruppe Räumen", "cost": 25000, "minutes": 10080, "premium": 5, "unlocks": ["lkw-k9", "thw-anh-brmg-r", "thw-anh-dle", "mlw-5"], "bays": [{"count": 1, "types": ["lkw-k9"]}, {"count": 1, "types": ["thw-anh-brmg-r"]}, {"count": 1, "types": ["thw-anh-dle"]}, {"count": 1, "types": ["mlw-5"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "fachgruppe-wassergefahren", "name": "Fachgruppe Wassergefahren", "cost": 500000, "minutes": 10080, "premium": 25, "unlocks": ["tauchkraftwagen", "lkw-7-lkr", "thw-anh-mzb", "thw-anh-schlb", "thw-anh-mzab"], "bays": [{"count": 1, "types": ["tauchkraftwagen"]}, {"count": 1, "types": ["lkw-7-lkr"]}, {"count": 1, "types": ["thw-anh-mzb"]}, {"count": 1, "types": ["thw-anh-schlb"]}, {"count": 1, "types": ["thw-anh-mzab"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "fachgruppe-ortung", "name": "Fachgruppe Ortung", "cost": 450000, "minutes": 10080, "premium": 25, "unlocks": ["mtw-ortung", "thw-anh-hund"], "bays": [{"count": 2, "types": ["mtw-ortung"]}, {"count": 2, "types": ["thw-anh-hund"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "fachgruppe-wasserschaden", "name": "Fachgruppe Wasserschaden/Pumpen", "cost": 200000, "minutes": 10080, "premium": 25, "unlocks": ["lkw-7-lbw-wp", "mlw-4", "thw-anh-swpu", "thw-anh-7"], "bays": [{"count": 1, "types": ["lkw-7-lbw-wp"]}, {"count": 1, "types": ["mlw-4"]}, {"count": 1, "types": ["thw-anh-swpu"]}, {"count": 1, "types": ["thw-anh-7"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "fachgruppe-schwere-bergung", "name": "Fachgruppe Schwere Bergung", "cost": 200000, "minutes": 10080, "premium": 25, "unlocks": ["mzgw-sb"], "bays": [{"count": 1, "types": ["mzgw-sb"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "fachgruppe-elektroversorgung", "name": "Fachgruppe Elektroversorgung", "cost": 200000, "minutes": 10080, "premium": 25, "unlocks": ["lkw-7-lbw-e", "thw-anh-nea-200"], "bays": [{"count": 1, "types": ["lkw-7-lbw-e"]}, {"count": 1, "types": ["thw-anh-nea-200"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "trupp-unbemannte-luftfahrt", "name": "Trupp Unbemannte Luftfahrtsysteme", "cost": 50000, "minutes": 7200, "premium": 15, "unlocks": ["mtw-ul"], "bays": [{"count": 1, "types": ["mtw-ul"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "fachzug-fuehrung", "name": "Fachzug Führung und Kommunikation", "cost": 300000, "minutes": 10080, "premium": 25, "unlocks": ["fuekw-thw", "fuekomkw", "thw-anh-fuela", "fmkw", "mtw-fk"], "bays": [{"count": 1, "types": ["fuekw-thw"]}, {"count": 1, "types": ["fuekomkw"]}, {"count": 1, "types": ["thw-anh-fuela"]}, {"count": 1, "types": ["fmkw"]}, {"count": 1, "types": ["mtw-fk"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "fachgruppe-logistik", "name": "Fachgruppe Logistik-Verpflegung", "cost": 50000, "minutes": 10080, "premium": 15, "unlocks": ["mtw-logv", "lkw-7-lbw-logv", "thw-anh-12-lbw"], "bays": [{"count": 1, "types": ["mtw-logv"]}, {"count": 1, "types": ["lkw-7-lbw-logv"]}, {"count": 1, "types": ["thw-anh-12-lbw"]}]},
        {"key": "fachgruppe-brueckenbau", "name": "Fachgruppe Brückenbau", "cost": 50000, "minutes": 10080, "premium": 15, "unlocks": ["mzgw-brb", "mobilkran", "thw-anh-plattform"], "bays": [{"count": 1, "types": ["mzgw-brb"]}, {"count": 1, "types": ["mobilkran"]}, {"count": 1, "types": ["thw-anh-plattform"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]},
        {"key": "ov-mannschaftstransport", "name": "Ortsverbands-Mannschaftstransportwagen", "cost": 50000, "minutes": 4320, "premium": 15, "unlocks": ["mtw-ov"], "bays": [{"count": 2, "types": ["mtw-ov"]}]}
    ]'::jsonb)
) AS n (key, extensions)
WHERE t.key = n.key;
