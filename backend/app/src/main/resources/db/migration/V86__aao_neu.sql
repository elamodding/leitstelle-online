-- AAO: Gruppen, Stichworte, Auffüllen und sofortiges Alarmieren.
-- Einträge in requirements_json dürfen jetzt auch "or" (gleichwertige Fahrzeuge) und "buildingId" (nur von dieser Wache) enthalten.
ALTER TABLE aao_presets
    ADD COLUMN folder  text    NOT NULL DEFAULT '',
    ADD COLUMN words   text[]  NOT NULL DEFAULT '{}',
    ADD COLUMN orgs    text[]  NOT NULL DEFAULT '{}',
    ADD COLUMN fill_up boolean NOT NULL DEFAULT false,
    ADD COLUMN direct  boolean NOT NULL DEFAULT false;
