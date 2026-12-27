-- Laufende Fahrten merken sich, wie viel schneller ein Booster sie schon macht. Sonst zählte er nach dem Update doppelt.
UPDATE vehicles v SET route_json = jsonb_set(v.route_json, '{boost}', to_jsonb(f.factor))
FROM (SELECT w.id, max(b.factor) AS factor FROM vehicles w
      -- Das Tempo steht seit der Alarmierung fest, abgefahren wird erst nach der Ausrückzeit.
      LEFT JOIN mission_vehicles mv ON mv.vehicle_id = w.id AND mv.mission_id = w.current_mission_id AND mv.state = 'ENROUTE'
      JOIN boosters b ON b.kind = 'SPEED' AND b.starts_at <= coalesce(mv.alarmed_at, w.depart_at) AND b.ends_at > coalesce(mv.alarmed_at, w.depart_at)
          AND (b.scope = 'PLAYER' AND b.user_id = w.user_id
               OR b.scope = 'ALLIANCE' AND b.alliance_id = (SELECT m.alliance_id FROM alliance_members m WHERE m.user_id = w.user_id))
      WHERE w.route_json IS NOT NULL AND w.arrive_at > now() GROUP BY w.id) f
WHERE v.id = f.id;

-- Schon eingesetzte und eingereihte Booster wirken ebenfalls auf laufende Fahrten.
INSERT INTO jobs (type, ref_id, run_at)
SELECT 'vehicle.booster', id, greatest(starts_at, now()) FROM boosters WHERE kind = 'SPEED' AND ends_at > now();
