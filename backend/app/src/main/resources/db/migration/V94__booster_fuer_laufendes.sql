-- Booster wirken auch auf schon laufende Bauarbeiten und Werbeaktionen. pace ist der Booster, der schon eingerechnet ist.
ALTER TABLE constructions ADD COLUMN pace double precision NOT NULL DEFAULT 1;
ALTER TABLE campaigns ADD COLUMN pace double precision NOT NULL DEFAULT 1;

UPDATE constructions c SET pace = f.factor FROM (
    SELECT c.id, max(o.factor) AS factor FROM constructions c JOIN buildings b ON b.id = c.building_id
        LEFT JOIN alliance_members m ON m.user_id = b.user_id
        JOIN boosters o ON o.kind = 'BUILD' AND c.started_at >= o.starts_at AND c.started_at < o.ends_at
            AND (o.scope = 'PLAYER' AND o.user_id = b.user_id OR o.scope = 'ALLIANCE' AND o.alliance_id = coalesce(b.alliance_id, m.alliance_id))
    GROUP BY c.id) f WHERE f.id = c.id;
UPDATE campaigns c SET pace = f.factor FROM (
    SELECT c.id, max(o.factor) AS factor FROM campaigns c LEFT JOIN alliance_members m ON m.user_id = c.user_id
        JOIN boosters o ON o.kind = 'STAFF' AND c.started_at >= o.starts_at AND c.started_at < o.ends_at
            AND (o.scope = 'PLAYER' AND o.user_id = c.user_id OR o.scope = 'ALLIANCE' AND o.alliance_id = m.alliance_id)
    WHERE c.state = 'RUNNING' GROUP BY c.id) f WHERE f.id = c.id;

-- Auch wer gerade einen Booster laufen oder eingereiht hat, bekommt die Wirkung.
INSERT INTO jobs (type, ref_id, run_at)
    SELECT CASE kind WHEN 'BUILD' THEN 'construction.booster' ELSE 'campaign.booster' END, id, greatest(starts_at, now())
    FROM boosters WHERE kind IN ('BUILD', 'STAFF') AND ends_at > now();
