-- Abrollbehälter für das THW, eigene Gebäude für das BALM und das Notfallmanagement der Bahn. Neues kommt aus den Startdaten, hier steht nur,
-- was sich an vorhandenen Einträgen ändert. Im Editor geänderte Erweiterungen behalten ihren Stand und bekommen nur das Neue dazu.

-- Der Anhänger EGS braucht keine Erweiterung und keinen eigenen Platz mehr.
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE WHEN x ->> 'key' = 'geruestsystem' THEN jsonb_set(jsonb_set(x, '{unlocks}', coalesce(x -> 'unlocks', '[]') - 'thw-anh-egs'),
        '{bays}', (SELECT coalesce(jsonb_agg(b), '[]') FROM jsonb_array_elements(coalesce(x -> 'bays', '[]')) b WHERE b -> 'types' <> '["thw-anh-egs"]')) ELSE x END ORDER BY n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY AS e(x, n))
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "geruestsystem"}]';

-- Jede Fachgruppe schaltet ihren Abrollbehälter frei und bringt einen Platz dafür mit.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE WHEN g.container IS NULL OR coalesce(x -> 'unlocks', '[]') @> g.container THEN x ELSE
        x || jsonb_build_object('unlocks', coalesce(x -> 'unlocks', '[]') || g.container, 'bays', coalesce(x -> 'bays', '[]') || g.bays) END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY AS e(x, n)
    LEFT JOIN (SELECT v.extension, jsonb_agg(v.name) AS container, jsonb_agg(jsonb_build_object('count', 1, 'types', jsonb_build_array(v.name))) AS bays FROM (VALUES
        ('tz1-notversorgung', 'thw-ab-licht'),
        ('fachgruppe-raeumen', 'thw-ab-mulde'),
        ('fachgruppe-raeumen', 'thw-ab-bagger'),
        ('fachgruppe-wassergefahren', 'thw-ab-boot'),
        ('fachgruppe-ortung', 'thw-ab-ortung'),
        ('fachgruppe-wasserschaden', 'thw-ab-pumpe'),
        ('fachgruppe-schwere-bergung', 'thw-ab-bergung'),
        ('fachgruppe-elektroversorgung', 'thw-ab-nea'),
        ('fachzug-fuehrung', 'thw-ab-fuehrung'),
        ('fachgruppe-logistik', 'thw-ab-kueche'),
        ('geruestsystem', 'thw-ab-egs'),
        ('fachgruppe-materialwirtschaft', 'thw-ab-werkstatt'),
        ('trupp-verbrauchsgueter', 'thw-ab-kraftstoff'),
        ('fachgruppe-brueckenbau', 'thw-ab-steg')
    ) v(extension, name) GROUP BY v.extension) g ON g.extension = x ->> 'key')
WHERE key = 'thw-ortsverband' AND jsonb_array_length(extensions_json) > 0;

-- Wachen mit diesen Erweiterungen bekommen auch die Einsätze der neuen Gebäude.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE WHEN x ->> 'key' = v.extension AND NOT jsonb_exists(x, 'countsAs') THEN x || jsonb_build_object('countsAs', v.counts) ELSE x END ORDER BY n)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY AS e(x, n))
FROM (VALUES ('polizeirevier', 'gueterverkehr', 'balm-kontrollstelle'), ('bundespolizeirevier', 'bahnpolizei', 'notfallmanagement-bahn'), ('feuerwache', 'notfallmanager', 'notfallmanagement-bahn')) v(building, extension, counts)
WHERE t.key = v.building AND jsonb_array_length(t.extensions_json) > 0;

UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["balm-kontrollstelle"]' WHERE key IN ('balm-kontrolle', 'balm-waage') AND NOT jsonb_exists(allowed_building_types_json, 'balm-kontrollstelle');
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["notfallmanagement-bahn"]' WHERE key = 'nfm-bahn' AND NOT jsonb_exists(allowed_building_types_json, 'notfallmanagement-bahn');

-- Freischaltung vorhandener Einsätze, soweit das Team sie nicht selbst geändert hat.
UPDATE mission_templates t SET unlock_json = v.fresh::jsonb FROM (VALUES
    ('thw-egs-giebel', '{"buildings": {"thw-ortsverband": 1}, "extensions": ["geruestsystem"], "vehicles": 2}', '{"buildings": {"thw-ortsverband": 1}, "vehicles": 2}'),
    ('thw-egs-steg', '{"buildings": {"thw-ortsverband": 1}, "extensions": ["geruestsystem"], "vehicles": 2}', '{"buildings": {"thw-ortsverband": 1}, "vehicles": 2}'),
    ('thw-egs-turm', '{"buildings": {"thw-ortsverband": 1}, "extensions": ["geruestsystem"]}', '{"buildings": {"thw-ortsverband": 1}}'),
    ('thw-egs-tribuene', '{"buildings": {"thw-ortsverband": 1}, "extensions": ["geruestsystem"], "vehicles": 4}', '{"buildings": {"thw-ortsverband": 1}, "vehicles": 4}'),
    ('thw-egs-treppe', '{"buildings": {"thw-ortsverband": 1}, "extensions": ["geruestsystem"], "vehicles": 2}', '{"buildings": {"thw-ortsverband": 1}, "vehicles": 2}'),
    ('bpa-nfm-weiche-vereist', '{"buildings": {"bundespolizeirevier": 1}}', '{"buildings": {"notfallmanagement-bahn": 1}}'),
    ('bpa-nfm-rangierschaden', '{"buildings": {"bundespolizeirevier": 1}}', '{"buildings": {"notfallmanagement-bahn": 1}}'),
    ('pol64-balm-lenkzeiten', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1}}'),
    ('pol64-balm-magnet', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}}'),
    ('pol64-balm-ueberladen-kipper', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1}}'),
    ('pol64-balm-transporter-paket', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}}'),
    ('pol64-balm-ladung-stahl', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}}'),
    ('pol64-balm-reifen-blank', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1}}'),
    ('pol64-balm-kabotage', '{"buildings": {"polizeirevier": 1}, "vehicles": 3}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}, "vehicles": 3}'),
    ('pol64-balm-abfall', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}}'),
    ('pol64-balm-tiertransport', '{"buildings": {"polizeirevier": 1, "feuerwache": 1}, "vehicles": 3}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1, "feuerwache": 1}, "vehicles": 3}'),
    ('pol64-balm-gefahrguttafel', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}}'),
    ('pol64-balm-schwertransport-begleitung', '{"buildings": {"polizeirevier": 1}, "vehicles": 3}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}, "vehicles": 3}'),
    ('pol64-balm-grosskontrolle', '{"buildings": {"polizeirevier": 1}, "vehicles": 6}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}, "vehicles": 6}'),
    ('pol64-balm-holzlaster', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1}}'),
    ('pol64-balm-fahrerkarte', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1}}'),
    ('pol64-balm-schrottauflieger', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1}}'),
    ('pol64-balm-maut-flucht', '{"buildings": {"polizeirevier": 1, "polizeihubschrauberstaffel": 1}, "vehicles": 4}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1, "polizeihubschrauberstaffel": 1}, "vehicles": 4}'),
    ('pol64-balm-bus-gepaeck', '{"buildings": {"polizeirevier": 1}}', '{"buildings": {"balm-kontrollstelle": 1, "polizeirevier": 1}}')
) v(key, old, fresh) WHERE t.key = v.key AND t.unlock_json = v.old::jsonb;
