-- Das Mehrzweckboot auf Anhänger zieht jetzt fast jedes Fahrzeug der Feuerwehr. Eigene Ergänzungen aus dem Editor bleiben.
UPDATE equipment_types t SET carriers_json = t.carriers_json || (
        SELECT coalesce(jsonb_agg(k ORDER BY n), '[]') FROM jsonb_array_elements('["gw-wasserrettung", "gw-taucher", "gw-tauchen", "mtf-stroemung", "gw-hochwasser", "gw-l1", "gw-l2-wasser", "gw-nachschub", "lkw-fw", "gw-l2", "mtf-l", "lf-l", "sw-1000", "sw-2000", "sw-kats", "sw-2000-tr", "hlf-20", "hlf-10", "rw", "hlf-16", "rw-1", "rw-2", "mtf", "mzf", "tsf-w", "lf-20", "tsf", "mlf", "lf-8-6", "lf-10", "lf-16-12", "lf-16-ts", "lf-20-kats", "lf-24", "tlf-2000", "tlf-3000", "tlf-4000", "tlf-16-25", "tlf-24-50", "lf-8", "lf-10-6", "lf-10-kats", "lf-16", "lf-20-16", "stlf-10-6", "stlf-20-25", "ulf", "tlf-8-18", "tlf-16-24", "tlf-16-45", "tlf-20-40", "tlf-20-40-sl", "tlf-24-48", "trotlf-16", "tlf-wald", "gtlf", "tlf-8-8", "tlf-16", "ptlf-4000", "tlf-3000-w", "tlf-5000-w", "gtlf-10000-w"]'::jsonb)
            WITH ORDINALITY AS c(k, n) WHERE NOT t.carriers_json @> jsonb_build_array(k))
WHERE key = 'anh-mzb';

-- Anhänger, für die es bisher kein Zugfahrzeug gab, bekommen eines, das auf der Wache steht und noch keinen zieht.
WITH boats AS (
    SELECT e.id, e.building_id, row_number() OVER (PARTITION BY e.building_id ORDER BY e.id) AS place
    FROM equipment e JOIN equipment_types t ON t.id = e.type_id WHERE t.key = 'anh-mzb' AND e.vehicle_id IS NULL
), carriers AS (
    SELECT v.id, v.building_id, row_number() OVER (PARTITION BY v.building_id ORDER BY c.n, v.id) AS place
    FROM vehicles v JOIN vehicle_types vt ON vt.id = v.type_id
    JOIN (SELECT k, n FROM equipment_types t, jsonb_array_elements_text(t.carriers_json) WITH ORDINALITY AS x(k, n)
          WHERE t.key = 'anh-mzb') c ON c.k = vt.key
    WHERE v.status IN (2, 6) AND NOT v.school_trip AND NOT EXISTS (SELECT 1 FROM equipment e
        JOIN equipment_types t ON t.id = e.type_id WHERE e.vehicle_id = v.id AND t.kind = 'TRAILER')
)
UPDATE equipment e SET vehicle_id = c.id FROM boats b JOIN carriers c ON c.building_id = b.building_id AND c.place = b.place
WHERE e.id = b.id;
