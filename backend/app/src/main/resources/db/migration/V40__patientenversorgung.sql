-- Sichtung, Krankheitsbild und Entscheidungen des Spielers je Patient.
ALTER TABLE mission_persons
    -- Schlüssel aus patient-conditions.json, leer bei Gefangenen und Krankentransporten
    ADD COLUMN condition_key text,
    -- Sichtungskategorie: 1 rot, 2 gelb, 3 grün
    ADD COLUMN severity smallint NOT NULL DEFAULT 3 CHECK (severity BETWEEN 1 AND 3),
    ADD COLUMN assessed boolean NOT NULL DEFAULT false,
    -- gewählte Maßnahmen, durch Komma getrennt
    ADD COLUMN measures text,
    -- GO: zügig transportieren, STAY: erst vor Ort stabilisieren
    ADD COLUMN course text CHECK (course IN ('GO', 'STAY')),
    -- Zu- oder Abschlag auf die Vergütung in Prozent
    ADD COLUMN score integer NOT NULL DEFAULT 0,
    ADD COLUMN urgent boolean NOT NULL DEFAULT false,
    ADD COLUMN worsened smallint NOT NULL DEFAULT 0,
    -- Bis dahin muss die Versorgung beginnen, sonst verschlechtert sich der Zustand
    ADD COLUMN worsens_at timestamptz,
    -- vorab angemeldetes Ziel
    ADD COLUMN target_building_id bigint REFERENCES buildings ON DELETE SET NULL,
    ADD COLUMN leaves_at timestamptz;

-- Wer gerade schon versorgt wird, gilt als gesichtet.
UPDATE mission_persons SET assessed = true WHERE state <> 'WAITING';
