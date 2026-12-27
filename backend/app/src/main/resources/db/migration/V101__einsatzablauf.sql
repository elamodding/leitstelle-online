-- Vorlagen: Wetter, bei dem sie vorkommen, besonderer Ablauf und Hilfe, die zusätzlich willkommen ist
ALTER TABLE mission_templates
    ADD COLUMN weather_json   jsonb,
    ADD COLUMN procedure_json jsonb,
    ADD COLUMN extras_json    jsonb;

ALTER TABLE missions
    -- Amtshilfe der Bundeswehr: Vorher rücken ihre Fahrzeuge nicht aus
    ADD COLUMN aid_until   timestamptz,
    -- Abschnitte vor der eigentlichen Arbeit: Strecke sperren, suchen, Bombe entschärfen
    ADD COLUMN phases_json jsonb,
    ADD COLUMN extras_json jsonb,
    -- Was sich erst vor Ort zeigt: FALSE, MILD oder WORSE
    ADD COLUMN surprise    text;

-- Sofortbereitschaft der Bundeswehr
ALTER TABLE vehicles ADD COLUMN standby boolean NOT NULL DEFAULT false;

-- Fahrt zum Folgeeinsatz mit oder ohne Sonderrechte
ALTER TABLE vehicle_queue ADD COLUMN lights boolean NOT NULL DEFAULT true;
