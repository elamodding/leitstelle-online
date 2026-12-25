-- Wache, in deren Umkreis der Einsatz entstand. Danach richtet sich, wie viele sie zugleich haben darf.
ALTER TABLE missions ADD COLUMN building_id bigint REFERENCES buildings ON DELETE SET NULL;
-- Wache, von der das Fahrzeug kam. Es kann später umziehen.
ALTER TABLE mission_vehicles ADD COLUMN building_id bigint REFERENCES buildings ON DELETE SET NULL;
-- Wache des Fahrzeugs, das die Person zum Ziel gebracht hat. Die Vergütung zählt für sie.
ALTER TABLE mission_persons ADD COLUMN carried_from bigint REFERENCES buildings ON DELETE SET NULL;

-- Die Statistik reicht 30 Tage zurück, ältere Fahrten bleiben ohne Wache.
UPDATE mission_vehicles mv SET building_id = v.building_id FROM vehicles v
WHERE v.id = mv.vehicle_id AND (mv.state <> 'RELEASED' OR mv.alarmed_at > now() - interval '31 days');
-- Bisher wurde die Wache nicht gespeichert. Für laufende und jüngere Einsätze gilt die nächste eigene mit Fahrzeugen.
UPDATE missions m SET building_id = (
    SELECT b.id FROM buildings b WHERE b.user_id = m.user_id
        AND EXISTS (SELECT 1 FROM vehicles v WHERE v.building_id = b.id)
    ORDER BY ST_Distance(b.geom, m.geom, false), b.id LIMIT 1)
WHERE NOT m.major AND m.special IS NULL AND (m.state = 'OPEN' OR m.created_at > now() - interval '30 days');

CREATE INDEX missions_building_ix ON missions (building_id, created_at) WHERE building_id IS NOT NULL;
CREATE INDEX mission_vehicles_building_ix ON mission_vehicles (building_id, alarmed_at) WHERE building_id IS NOT NULL;
CREATE INDEX mission_persons_carried_ix ON mission_persons (carried_from) WHERE carried_from IS NOT NULL;
