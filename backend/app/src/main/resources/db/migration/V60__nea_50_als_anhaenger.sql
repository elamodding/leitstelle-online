-- Die NEA 50 des THW ist ein Anhänger hinter dem MzGW. Den eigenen Lkw dafür gibt es nicht mehr: Vorhandene werden zu
-- Zugfahrzeug und Anhänger, auch mitten im Einsatz. Neue Datenbanken kennen den Lkw nicht.
-- Datenbanken aus der Zeit vor den Anhängern kennen ihn noch nicht, die Vorlagen kommen erst nach den Migrationen.
INSERT INTO equipment_types (key, name, short_name, kind, cost, size, carriers_json, capabilities_json, min_crew,
    required_trainings_json, allowed_building_types_json)
SELECT 'thw-anh-nea-50', 'Netzersatzanlage 50 kVA auf Anhänger', 'NEA 50 (Anhänger)', 'TRAILER', 16000, 0, '["mzgw"]',
    '{"roles": ["NEA"], "category": "Fachgruppe Notversorgung", "order": 3002}', 0, '[]', '["thw-ortsverband"]'
WHERE EXISTS (SELECT 1 FROM vehicle_types WHERE key = 'nea-50')
ON CONFLICT (key) DO NOTHING;

INSERT INTO equipment (user_id, building_id, type_id, vehicle_id, bought_in)
SELECT v.user_id, v.building_id, e.id, v.id, v.bought_in
FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN equipment_types e ON e.key = 'thw-anh-nea-50'
WHERE t.key = 'nea-50' ORDER BY v.id;

-- Als erstes Fahrzeug eines Ortsverbands im Bau bestellt: Der Anhänger wartet dort auf sein Zugfahrzeug.
INSERT INTO equipment (user_id, building_id, type_id, bought_in)
SELECT b.user_id, b.id, e.id, b.id
FROM constructions c JOIN buildings b ON b.id = c.building_id JOIN vehicle_types t ON t.id = c.vehicle_type_id
JOIN equipment_types e ON e.key = 'thw-anh-nea-50'
WHERE t.key = 'nea-50' AND b.user_id IS NOT NULL;
UPDATE constructions c SET vehicle_type_id = n.id FROM vehicle_types t, vehicle_types n
WHERE c.vehicle_type_id = t.id AND t.key = 'nea-50' AND n.key = 'mzgw';

-- Der MzGW fährt mit mindestens drei Kräften, der Lkw fuhr auch mit zwei. Die dritte kommt neu dazu, sonst stünde er still.
WITH thin AS (
    SELECT v.id FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN buildings b ON b.id = v.building_id
    WHERE t.key = 'nea-50' AND NOT b.volunteer AND v.crew = 2
        AND (SELECT count(*) FROM personnel p WHERE p.vehicle_id = v.id) = 2
), hired AS (
    INSERT INTO personnel (user_id, building_id, vehicle_id, name)
    SELECT v.user_id, v.building_id, v.id, 'Kim Lehmann' FROM vehicles v JOIN thin ON thin.id = v.id)
UPDATE vehicles SET crew = 3 FROM thin WHERE thin.id = vehicles.id;

-- Kennung des MzGW, wenn sie am Ort noch frei ist. Selbst vergebene Funkrufnamen bleiben.
DO $$
DECLARE
    truck record;
    wanted text;
BEGIN
    FOR truck IN SELECT v.id, v.callsign FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id
                 WHERE t.key = 'nea-50' AND v.callsign ~ '^Heros .*(24|28|73)/43$' ORDER BY v.id LOOP
        SELECT w.name INTO wanted FROM (SELECT regexp_replace(truck.callsign, '(24|28|73)/43$', c.code) AS name, c.n
            FROM (VALUES ('24/55', 1), ('28/55', 2), ('73/55', 3)) AS c (code, n)) w
        WHERE NOT EXISTS (SELECT 1 FROM vehicles o WHERE o.callsign = w.name) ORDER BY w.n LIMIT 1;
        IF wanted IS NOT NULL THEN
            UPDATE vehicles SET callsign = wanted WHERE id = truck.id;
        END IF;
    END LOOP;
END $$;

-- Der MzGW braucht keinen Lehrgang. Wer nur deshalb außer Dienst stand, ist wieder einsatzbereit.
UPDATE vehicles v SET type_id = n.id, version = v.version + 1, status = CASE WHEN v.status = 6 AND NOT v.out_of_service
    AND v.crew >= n.min_crew AND v.unavailable_until IS NULL AND v.course_id IS NULL AND v.duty_json IS NULL
    AND NOT EXISTS (SELECT 1 FROM buildings b WHERE b.id = v.building_id AND b.volunteer)
    AND n.required_trainings_json = '[]' THEN 2 ELSE v.status END
FROM vehicle_types t, vehicle_types n WHERE v.type_id = t.id AND t.key = 'nea-50' AND n.key = 'mzgw';

UPDATE vehicle_types SET active = false WHERE key = 'nea-50';

-- Alarmvorlagen suchen jetzt nach der Netzersatzanlage statt nach dem Lkw.
UPDATE aao_presets SET requirements_json = (
    SELECT jsonb_agg(jsonb_build_object('kind', kind, 'key', key, 'count', least(count, 50)) ORDER BY n)
    FROM (SELECT CASE WHEN m.role IS NULL THEN i.item ->> 'kind' ELSE 'role' END AS kind,
                 coalesce(m.role, i.item ->> 'key') AS key, sum((i.item ->> 'count')::int) AS count, min(i.n) AS n
          FROM jsonb_array_elements(requirements_json) WITH ORDINALITY AS i (item, n)
          LEFT JOIN (VALUES ('nea-50', 'NEA')) AS m (vehicle, role) ON m.vehicle = i.item ->> 'key' AND i.item ->> 'kind' = 'type'
          GROUP BY 1, 2) merged)
WHERE jsonb_path_exists(requirements_json, '$[*] ? (@.kind == "type" && @.key == "nea-50")');

-- Den Anhänger gibt es erst mit der Fachgruppe Notversorgung. Vorher sollen auch keine Einsätze kommen, die ihn verlangen.
UPDATE mission_templates SET unlock_json = unlock_json || '{"extensions": ["tz1-notversorgung", "tz2-notversorgung"]}'
WHERE key IN ('thw-stromausfall-pflegeheim', 'thw-kuehlhaus-strom')
    AND unlock_json = '{"buildings": {"thw-ortsverband": 1}, "vehicles": 2}';
