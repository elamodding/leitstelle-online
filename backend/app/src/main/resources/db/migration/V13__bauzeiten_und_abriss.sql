-- Bauzeiten: Ein Eintrag je laufendem Bau. Neue Gebäude sind bis dahin leer und nicht nutzbar.
CREATE TABLE constructions (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    building_id     bigint NOT NULL REFERENCES buildings (id) ON DELETE CASCADE,
    kind            text NOT NULL CHECK (kind IN ('BUILDING', 'LEVEL', 'EXTENSION')),
    -- Schlüssel der Erweiterung.
    key             text,
    -- Beim Bau mitbestelltes erstes Fahrzeug.
    vehicle_type_id bigint REFERENCES vehicle_types (id),
    started_at      timestamptz NOT NULL,
    ends_at         timestamptz NOT NULL,
    CHECK ((kind = 'EXTENSION') = (key IS NOT NULL))
);
CREATE UNIQUE INDEX constructions_ux ON constructions (building_id, kind, coalesce(key, ''));

-- Wofür der Verbund gezahlt hat, damit ein früher Abriss alles erstatten kann.
ALTER TABLE alliance_transactions ADD COLUMN building_id bigint;
UPDATE alliance_transactions t SET building_id = b.id FROM buildings b
WHERE b.alliance_id = t.alliance_id AND t.reason = 'Bau: ' || b.name
    AND abs(extract(epoch FROM t.created_at - b.created_at)) < 5;
-- Erstattet werden nur Fahrzeuge, die in diesem Gebäude gekauft wurden. Ältere gelten als dort gekauft, wo sie stehen.
ALTER TABLE vehicles ADD COLUMN bought_in bigint;
UPDATE vehicles SET bought_in = building_id;
-- Gebäude, mit dem jemand als Grundpersonal kam. Sonst ließe sich Personal mit Bau und Abriss kostenlos gewinnen.
ALTER TABLE personnel ADD COLUMN starter_of bigint;
CREATE INDEX personnel_starter_ix ON personnel (starter_of) WHERE starter_of IS NOT NULL;
CREATE INDEX transactions_building_ix ON transactions (ref_id) WHERE ref_type IN ('building', 'vehicle-order', 'vehicle');
CREATE INDEX alliance_transactions_building_ix ON alliance_transactions (building_id) WHERE building_id IS NOT NULL;

-- Ausbaustufen beginnen jetzt bei 0 und bringen Wachen je einen Stellplatz. Bisher vervielfachte die Stufe die
-- Grundausstattung. Vorhandene Wachen behalten ihre Stellplätze: als Ausbaustufe, ein Rest als bonus_slots.
-- Im Admin-Bereich bearbeitete Gebäudetypen bleiben, wie sie sind.
ALTER TABLE buildings ALTER COLUMN level SET DEFAULT 0;
CREATE TEMP TABLE new_types ON COMMIT DROP AS
SELECT t.id, t.base_slots AS old_slots, n.* FROM (VALUES
    ('feuerwache', 50000, 1, 9, '[]'::jsonb),
    ('rettungswache', 45000, 1, 9, '[]'::jsonb),
    ('notarztstandort', 30000, 1, 5, '[]'::jsonb),
    ('polizeirevier', 50000, 1, 9, '[{"key": "zellentrakt", "name": "Zellentrakt mit 5 Zellen", "cost": 25000, "cells": 5, "minutes": 30}]'::jsonb),
    ('bereitschaftspolizei', 70000, 1, 9, '[]'::jsonb),
    ('krankenhaus', 90000, 0, 0, '[{"key": "intensivstation", "name": "Intensivstation mit 4 Betten", "cost": 45000, "beds": 4, "minutes": 150}, {"key": "kardiologie", "name": "Fachabteilung Kardiologie", "cost": 40000, "beds": 2, "departments": ["Kardiologie"], "minutes": 120}, {"key": "unfallchirurgie", "name": "Fachabteilung Unfallchirurgie", "cost": 40000, "beds": 2, "departments": ["Unfallchirurgie"], "minutes": 180, "requires": ["intensivstation"]}, {"key": "neurologie", "name": "Fachabteilung Neurologie", "cost": 40000, "beds": 2, "departments": ["Neurologie"], "minutes": 240, "requires": ["intensivstation", "kardiologie"]}, {"key": "paediatrie", "name": "Fachabteilung Pädiatrie", "cost": 35000, "beds": 2, "departments": ["Pädiatrie"], "minutes": 120, "minBeds": 16}, {"key": "bettenhaus", "name": "Bettenhaus mit 10 Betten", "cost": 50000, "beds": 10, "minutes": 90}]'::jsonb),
    ('feuerwehrschule', 120000, 0, 0, '[{"key": "lehrsaal", "name": "Zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 45}, {"key": "lehrsaal-2", "name": "Zweiter zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 60}]'::jsonb),
    ('rettungsschule', 110000, 0, 0, '[{"key": "lehrsaal", "name": "Zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 45}, {"key": "lehrsaal-2", "name": "Zweiter zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 60}]'::jsonb),
    ('polizeischule', 115000, 0, 0, '[{"key": "lehrsaal", "name": "Zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 45}, {"key": "lehrsaal-2", "name": "Zweiter zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 60}]'::jsonb),
    ('zentralgewahrsam', 85000, 0, 0, '[{"key": "gewahrsamstrakt", "name": "Gewahrsamstrakt mit 10 Zellen", "cost": 45000, "cells": 10, "minutes": 45}, {"key": "gewahrsamstrakt-2", "name": "Zweiter Gewahrsamstrakt mit 10 Zellen", "cost": 45000, "cells": 10, "minutes": 60}]'::jsonb),
    ('luftrettungsstation', 240000, 1, 3, '[]'::jsonb),
    ('polizeihubschrauberstaffel', 230000, 1, 3, '[]'::jsonb),
    ('thw-ortsverband', 75000, 1, 9, '[]'::jsonb),
    ('seg-standort', 60000, 1, 7, '[]'::jsonb),
    ('wasserrettungswache', 60000, 1, 7, '[]'::jsonb),
    ('bergrettungswache', 65000, 1, 7, '[]'::jsonb),
    ('seenotrettungsstation', 80000, 1, 7, '[]'::jsonb),
    ('katastrophenschutzschule', 115000, 0, 0, '[{"key": "lehrsaal", "name": "Zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 45}, {"key": "lehrsaal-2", "name": "Zweiter zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 60}]'::jsonb),
    ('wasserrettungsschule', 105000, 0, 0, '[{"key": "lehrsaal", "name": "Zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 45}, {"key": "lehrsaal-2", "name": "Zweiter zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 60}]'::jsonb),
    ('bergrettungsschule', 105000, 0, 0, '[{"key": "lehrsaal", "name": "Zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 45}, {"key": "lehrsaal-2", "name": "Zweiter zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 60}]'::jsonb),
    ('seenotrettungsschule', 105000, 0, 0, '[{"key": "lehrsaal", "name": "Zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 45}, {"key": "lehrsaal-2", "name": "Zweiter zusätzlicher Lehrsaal", "cost": 40000, "classrooms": 1, "minutes": 60}]'::jsonb)
) AS n (key, cost, slots, max_level, extensions) JOIN building_types t ON t.key = n.key
WHERE NOT EXISTS (SELECT 1 FROM content_versions v WHERE v.kind = 'building-types' AND v.key = t.key);

WITH old AS (
    SELECT b.id, n.max_level, t.base_slots * b.level + b.bonus_slots + coalesce((
        SELECT sum((e ->> 'slots')::int) FROM jsonb_array_elements(t.extensions_json) e
        WHERE jsonb_exists(b.extensions_json, e ->> 'key') AND jsonb_exists(e, 'slots')), 0) AS slots
    FROM buildings b JOIN building_types t ON t.id = b.type_id JOIN new_types n ON n.id = t.id WHERE n.slots > 0
)
UPDATE buildings b SET level = greatest(0, least(old.max_level, old.slots - 1)),
    bonus_slots = greatest(0, old.slots - 1 - old.max_level),
    extensions_json = (SELECT coalesce(jsonb_agg(k), '[]') FROM jsonb_array_elements(b.extensions_json) k
        WHERE EXISTS (SELECT 1 FROM new_types n, jsonb_array_elements(n.extensions) e
            WHERE n.id = b.type_id AND e -> 'key' = k))
FROM old WHERE old.id = b.id;

UPDATE buildings b SET level = b.level - 1,
    bonus_slots = CASE WHEN t.base_slots > 0 THEN b.bonus_slots + (t.base_slots - 1) * (b.level - 1) ELSE 0 END
FROM building_types t WHERE t.id = b.type_id AND b.level > 0
    AND NOT EXISTS (SELECT 1 FROM new_types n WHERE n.id = t.id AND n.slots > 0);

UPDATE building_types t SET base_cost = n.cost, base_slots = n.slots, extensions_json = n.extensions
FROM new_types n WHERE n.id = t.id;

-- Rückerstattungen beim Abriss betreffen nur Baukosten.
UPDATE transactions SET ref_type = 'campaign' WHERE ref_type = 'building' AND reason LIKE 'Personalwerbung: %';
UPDATE transactions SET ref_type = 'course' WHERE ref_type = 'building' AND reason LIKE 'Lehrgang: %';
