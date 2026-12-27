-- Bereitstellungsräume: Dort stehen Fahrzeuge einsatzbereit, egal wie weit es zu ihrer Wache ist.
CREATE TABLE staging_areas (
    id            bigserial PRIMARY KEY,
    -- Ohne Besitzer steht er allen offen und gehört zu einer globalen Großschadenslage.
    user_id       bigint REFERENCES users ON DELETE CASCADE,
    deployment_id bigint UNIQUE REFERENCES deployments ON DELETE CASCADE,
    -- Kein Fremdschlüssel: Auch nach dem Löschen des Einsatzes muss der Raum noch zu finden sein.
    mission_id    bigint,
    name          text                   NOT NULL,
    address       text                   NOT NULL,
    geom          geography(Point, 4326) NOT NULL,
    opens_at      timestamptz            NOT NULL DEFAULT now(),
    CHECK ((user_id IS NULL) = (deployment_id IS NOT NULL))
);
CREATE INDEX staging_areas_user_ix ON staging_areas (user_id);

ALTER TABLE vehicles ADD COLUMN staging_id bigint REFERENCES staging_areas ON DELETE SET NULL;
CREATE INDEX vehicles_staging_ix ON vehicles (staging_id) WHERE staging_id IS NOT NULL;
