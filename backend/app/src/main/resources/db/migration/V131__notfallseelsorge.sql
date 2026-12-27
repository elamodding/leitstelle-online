-- Eigene Dienststelle der Notfallseelsorge. Gebäude, Fahrzeuge und neue Einsätze kommen aus den Startdaten, hier steht nur,
-- was sich an vorhandenen Einträgen ändert.

-- Wachen mit der Erweiterung bekommen auch die Einsätze der Dienststelle.
UPDATE building_types t SET extensions_json = (SELECT jsonb_agg(CASE WHEN x ->> 'key' = 'krisenintervention' AND NOT jsonb_exists(x, 'countsAs')
        THEN x || '{"countsAs": "notfallseelsorge"}' ELSE x END ORDER BY n) FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY AS e(x, n))
WHERE t.key IN ('feuerwache', 'rettungswache', 'seg-standort') AND jsonb_array_length(t.extensions_json) > 0;

UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["notfallseelsorge"]'
WHERE key IN ('psnv-wagen', 'psnv-bus') AND NOT jsonb_exists(allowed_building_types_json, 'notfallseelsorge');

-- Betreuungseinsätze gehen an Dienststellen und an Wachen mit der Erweiterung, soweit das Team sie nicht selbst geändert hat.
UPDATE mission_templates t SET unlock_json = v.fresh::jsonb FROM (VALUES
    ('rd64-psnv-todesnachricht', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-erfolglose-wiederbelebung', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-sturmschaden', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-raubueberfall', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-lokfuehrer', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-unfallzeugen', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-schule-lehrer', '{"buildings": {"rettungswache": 1}, "vehicles": 3}', '{"buildings": {"notfallseelsorge": 1}, "vehicles": 3}'),
    ('rd64-psnv-brand-nachbarn', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-vermisst', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-arbeitsunfall', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-badesee', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-stellwerk-reisende', '{"buildings": {"rettungswache": 1}, "vehicles": 3}', '{"buildings": {"notfallseelsorge": 1}, "vehicles": 3}'),
    ('rd64-psnv-pflegeheim', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}'),
    ('rd64-psnv-hotel-reisegruppe', '{"buildings": {"rettungswache": 1}}', '{"buildings": {"notfallseelsorge": 1}}')
) v(key, old, fresh) WHERE t.key = v.key AND t.unlock_json = v.old::jsonb;
