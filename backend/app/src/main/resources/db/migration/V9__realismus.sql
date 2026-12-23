-- Notrufabfrage, Hilfsfrist-Statistik und Fahrzeugauslastung.

-- Meldebild der Vorlage. NULL heißt: noch nicht aus den mitgelieferten Daten übernommen, 'null': es gibt keins.
ALTER TABLE mission_templates ADD COLUMN call_json jsonb;

-- RINGING: noch nicht eingestuft. CLASSIFIED: eingestuft, aber noch niemand vor Ort. CONFIRMED: Lage geklärt.
ALTER TABLE missions
    ADD COLUMN call_state       text CHECK (call_state IN ('RINGING', 'CLASSIFIED', 'CONFIRMED')),
    ADD COLUMN call_json        jsonb,
    ADD COLUMN call_correct     boolean,
    ADD COLUMN first_arrival_at timestamptz;

-- Kaufdatum für die Auslastung. Bei vorhandenen Fahrzeugen ist es unbekannt (NULL).
ALTER TABLE vehicles ADD COLUMN bought_at timestamptz;
ALTER TABLE vehicles ALTER COLUMN bought_at SET DEFAULT now();

ALTER TABLE mission_vehicles ADD COLUMN released_at timestamptz;

-- Die erste Ankunft wurde bisher nicht gespeichert. Näherung aus den geplanten Ankunftszeiten: Vor Beginn der
-- Arbeit war sicher schon jemand da, ebenso, wenn jetzt ein Fahrzeug vor Ort ist. Zurückgerufene Fahrzeuge können die Zeit etwas zu günstig erscheinen lassen.
UPDATE missions m SET first_arrival_at = a.at
FROM (SELECT mv.mission_id, min(mv.arrive_at) AS at
      FROM mission_vehicles mv JOIN missions x ON x.id = mv.mission_id
      WHERE mv.arrive_at <= x.started_at OR mv.state = 'ON_SITE'
      GROUP BY mv.mission_id) a
WHERE a.mission_id = m.id;

CREATE INDEX missions_user_created_ix ON missions (user_id, created_at);
CREATE INDEX missions_user_finished_ix ON missions (user_id, finished_at);
CREATE INDEX transactions_user_created_ix ON transactions (user_id, created_at);
CREATE INDEX missions_done_ix ON missions (finished_at, user_id) WHERE state = 'DONE';
