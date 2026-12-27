-- Disponenten sammeln Erfahrung, lernen ein Fachgebiet, haben Schichten und einen Schichtleiter.
ALTER TABLE dispatchers
    ADD COLUMN experience  int     NOT NULL DEFAULT 0,
    ADD COLUMN focus       text,
    -- Bis dahin läuft der Fachlehrgang, so lange arbeitet er nicht.
    ADD COLUMN focus_until timestamptz,
    ADD COLUMN shift       text    NOT NULL DEFAULT 'ALWAYS' CHECK (shift IN ('ALWAYS', 'EARLY', 'LATE', 'NIGHT')),
    ADD COLUMN lead        boolean NOT NULL DEFAULT false;
CREATE UNIQUE INDEX dispatchers_one_lead ON dispatchers (building_id) WHERE lead;

-- Wann der Spieler zuletzt mit dem Anrufer gesprochen hat. So lange übernimmt ihm niemand den Einsatz.
ALTER TABLE missions ADD COLUMN call_at timestamptz;

-- Wer schon da ist, fängt nicht bei null an: Seine Einsätze stehen mit seinem Namen fest, bei älteren fehlt die Leitstelle.
UPDATE dispatchers d SET experience = (SELECT count(*) FROM missions m JOIN buildings b ON b.id = d.building_id WHERE m.dispatcher = d.name
    AND (m.center_id = d.building_id OR m.center_id IS NULL AND m.user_id = b.user_id) AND m.dispatched_at >= d.hired_at);

-- Vorgaben des Spielers, wann und was seine Leitstelle übernimmt. NULL = die üblichen.
ALTER TABLE buildings ADD COLUMN control_rules jsonb;

-- Erweiterungen der Leitstelle, in der Feuerwache nur mit der ILS
UPDATE building_types t SET extensions_json = coalesce(t.extensions_json, '[]') || (SELECT coalesce(jsonb_agg(n ORDER BY o), '[]') FROM jsonb_array_elements('[{"key": "einsatzleitraum-2", "name": "Zweiter Einsatzleitraum", "cost": 150000, "minutes": 240, "control": {"desks": 5}}, {"key": "einsatzleitraum-3", "name": "Dritter Einsatzleitraum", "cost": 250000, "minutes": 480, "requires": ["einsatzleitraum-2"], "control": {"desks": 5}}, {"key": "einsatzleitrechner", "name": "Moderner Einsatzleitrechner", "cost": 120000, "minutes": 180, "control": {"speed": 30}}, {"key": "notrufabfrage", "name": "Zusätzliche Notrufabfrageplätze", "cost": 100000, "minutes": 180, "control": {"perDay": 3}}, {"key": "schulungsraum", "name": "Schulungsraum für Disponenten", "cost": 100000, "minutes": 180, "control": {"training": 30, "courses": true}}, {"key": "lagezentrum", "name": "Lagezentrum", "cost": 300000, "minutes": 720, "requires": ["einsatzleitrechner"], "control": {"credits": 10}}, {"key": "alarmserver", "name": "Digitalfunk und Alarmserver", "cost": 150000, "minutes": 300, "control": {"turnout": 10}}]'::jsonb) WITH ORDINALITY AS a (n, o)
        WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) x WHERE x ->> 'key' = n ->> 'key'))
WHERE key = 'leitstelle';
UPDATE building_types t SET extensions_json = coalesce(t.extensions_json, '[]') || (SELECT coalesce(jsonb_agg(n ORDER BY o), '[]') FROM jsonb_array_elements('[{"key": "einsatzleitraum-2", "name": "Zweiter Einsatzleitraum", "cost": 150000, "minutes": 240, "requires": ["ils"], "control": {"desks": 5}}, {"key": "einsatzleitraum-3", "name": "Dritter Einsatzleitraum", "cost": 250000, "minutes": 480, "requires": ["ils", "einsatzleitraum-2"], "control": {"desks": 5}}, {"key": "einsatzleitrechner", "name": "Moderner Einsatzleitrechner", "cost": 120000, "minutes": 180, "requires": ["ils"], "control": {"speed": 30}}, {"key": "notrufabfrage", "name": "Zusätzliche Notrufabfrageplätze", "cost": 100000, "minutes": 180, "requires": ["ils"], "control": {"perDay": 3}}, {"key": "schulungsraum", "name": "Schulungsraum für Disponenten", "cost": 100000, "minutes": 180, "requires": ["ils"], "control": {"training": 30, "courses": true}}, {"key": "lagezentrum", "name": "Lagezentrum", "cost": 300000, "minutes": 720, "requires": ["ils", "einsatzleitrechner"], "control": {"credits": 10}}, {"key": "alarmserver", "name": "Digitalfunk und Alarmserver", "cost": 150000, "minutes": 300, "requires": ["ils"], "control": {"turnout": 10}}]'::jsonb) WITH ORDINALITY AS a (n, o)
        WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(t.extensions_json) x WHERE x ->> 'key' = n ->> 'key'))
WHERE key = 'feuerwache' AND extensions_json @> '[{"key": "ils"}]';
