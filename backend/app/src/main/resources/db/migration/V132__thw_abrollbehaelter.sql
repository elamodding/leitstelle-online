-- Das THW hat im Spiel nur noch Abrollbehälter, die es bei echten Ortsverbänden gibt. Was wegfällt, wird erstattet: mit dem gezahlten Preis, ohne Buchung mit dem Preis aus dem Katalog.
-- Neue Behälter, Funktionen und Einsätze kommen aus den Startdaten. Datenbanken ohne die alten Behälter lässt das hier in Ruhe.
CREATE TEMP TABLE gone ON COMMIT DROP AS SELECT id, key, cost FROM equipment_types
    WHERE key IN ('thw-ab-bagger', 'thw-ab-boot', 'thw-ab-ortung', 'thw-ab-pumpe', 'thw-ab-kueche', 'thw-ab-kraftstoff', 'thw-ab-steg');

WITH refund AS (
    SELECT e.user_id, sum(coalesce((SELECT -t.amount FROM transactions t WHERE t.user_id = e.user_id AND t.ref_type = 'equipment' AND t.ref_id = e.id
        AND t.amount <= 0 ORDER BY t.id LIMIT 1), g.cost))::bigint AS amount
    FROM equipment e JOIN gone g ON g.id = e.type_id GROUP BY e.user_id
), paid AS (
    UPDATE users u SET credits = CASE WHEN u.social THEN u.credits ELSE u.credits + r.amount END FROM refund r WHERE u.id = r.user_id
    RETURNING u.id, r.amount, u.credits)
INSERT INTO transactions (user_id, amount, balance_after, reason, ref_type)
SELECT id, amount, credits, 'Erstattung: Abrollbehälter, die es beim THW nicht mehr gibt', 'refund' FROM paid WHERE amount > 0;

DELETE FROM container_errands WHERE equipment_id IN (SELECT e.id FROM equipment e JOIN gone g ON g.id = e.type_id);
DELETE FROM dropped_containers WHERE equipment_id IN (SELECT e.id FROM equipment e JOIN gone g ON g.id = e.type_id);
DELETE FROM equipment WHERE type_id IN (SELECT id FROM gone);
UPDATE equipment_types SET active = false WHERE id IN (SELECT id FROM gone);

-- Diese vier bleiben mit ihrem Zweck und heißen jetzt wie ihre Vorbilder. Eigene Namen des Teams bleiben.
UPDATE equipment_types t SET name = v.name, short_name = v.short FROM (VALUES
    ('thw-ab-licht', 'Abrollbehälter Licht und Strom', 'Abrollbehälter Beleuchtung', 'AB Beleuchtung'),
    ('thw-ab-nea', 'Abrollbehälter Netzersatzanlage 400 kVA', 'Abrollbehälter Strom 250 kVA', 'AB Strom'),
    ('thw-ab-bergung', 'Abrollbehälter Schwere Bergung', 'Abrollbehälter Rüst- und Abstützmaterial', 'AB Rüst'),
    ('thw-ab-fuehrung', 'Abrollbehälter Führung und Lage', 'Abrollbehälter Betreuung und Führungsstelle', 'AB Betreuung')
) v(key, old, name, short) WHERE t.key = v.key AND t.name = v.old;

-- Die Fachgruppen verlieren die alten Behälter samt Platz, zwei bekommen dafür einen neuen. Wer Versionen überspringt, hat die Behälter noch gar nicht,
-- aber schon ihre Freischaltung aus V120. Deshalb zählt hier die feste Liste.
UPDATE building_types t SET extensions_json = (
    SELECT jsonb_agg(CASE WHEN n.key IS NULL AND NOT jsonb_exists_any(coalesce(x -> 'unlocks', '[]'), g.keys) THEN x ELSE x || jsonb_build_object(
        'unlocks', (SELECT coalesce(jsonb_agg(u ORDER BY i), '[]') FROM jsonb_array_elements(coalesce(x -> 'unlocks', '[]')) WITH ORDINALITY AS a(u, i)
                WHERE NOT u #>> '{}' = ANY (g.keys) AND u #>> '{}' IS DISTINCT FROM n.key)
            || CASE WHEN n.key IS NULL THEN '[]' ELSE jsonb_build_array(n.key) END,
        'bays', (SELECT coalesce(jsonb_agg(CASE WHEN jsonb_exists_any(b -> 'types', g.keys) THEN b || jsonb_build_object('types', (b -> 'types') - g.keys) ELSE b END ORDER BY i), '[]')
                FROM jsonb_array_elements(coalesce(x -> 'bays', '[]')) WITH ORDINALITY AS a(b, i) WHERE NOT (b -> 'types') <@ to_jsonb(g.keys))
            || CASE WHEN n.key IS NULL THEN '[]' ELSE jsonb_build_array(jsonb_build_object('count', 1, 'types', jsonb_build_array(n.key))) END) END ORDER BY pos)
    FROM jsonb_array_elements(t.extensions_json) WITH ORDINALITY AS e(x, pos)
    LEFT JOIN (VALUES ('fachgruppe-wasserschaden', 'thw-ab-hochwasser'), ('trupp-verbrauchsgueter', 'thw-ab-logistik')) n(extension, key) ON n.extension = x ->> 'key')
FROM (SELECT ARRAY['thw-ab-bagger', 'thw-ab-boot', 'thw-ab-ortung', 'thw-ab-pumpe', 'thw-ab-kueche', 'thw-ab-kraftstoff', 'thw-ab-steg'] AS keys) g
WHERE t.key = 'thw-ortsverband' AND jsonb_array_length(t.extensions_json) > 0;

UPDATE building_types SET extensions_json = extensions_json || '[{"key": "fachgruppe-oelschaden", "name": "Fachgruppe Ölschaden", "cost": 200000, "minutes": 720, "unlocks": ["thw-ab-separation"],
    "bays": [{"count": 1, "types": ["thw-ab-separation"]}], "requires": ["tz1-notversorgung", "tz1-zugtrupp"]}]'
WHERE key = 'thw-ortsverband' AND extensions_json @> '[{"key": "tz1-notversorgung"}, {"key": "tz1-zugtrupp"}]' AND NOT extensions_json @> '[{"key": "fachgruppe-oelschaden"}]';

-- Kraftstoff bringt jetzt der Lastwagen des Trupps, damit seine Einsätze lösbar bleiben.
UPDATE vehicle_types SET capabilities_json = jsonb_set(capabilities_json, '{roles}', coalesce(capabilities_json -> 'roles', '[]') || '["KRAFTSTOFF"]')
WHERE key = 'mlw-4-logvg' AND NOT coalesce(capabilities_json -> 'roles', '[]') @> '["KRAFTSTOFF"]';
