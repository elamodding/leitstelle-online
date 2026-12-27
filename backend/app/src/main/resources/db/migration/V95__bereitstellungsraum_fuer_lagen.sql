-- Ein globaler Bereitstellungsraum kann für mehrere Großschadenslagen da sein und auch ohne eine bestehen.
CREATE TABLE staging_links (
    id            bigserial PRIMARY KEY,
    staging_id    bigint NOT NULL REFERENCES staging_areas ON DELETE CASCADE,
    deployment_id bigint UNIQUE REFERENCES deployments ON DELETE SET NULL,
    -- Kein Fremdschlüssel: Auch nach dem Löschen des Einsatzes muss der Raum noch zu finden sein.
    mission_id    bigint UNIQUE
);
CREATE INDEX staging_links_staging_ix ON staging_links (staging_id);

INSERT INTO staging_links (staging_id, deployment_id, mission_id)
SELECT s.id, s.deployment_id, s.mission_id FROM staging_areas s
WHERE s.user_id IS NULL AND CASE
    WHEN s.mission_id IS NOT NULL THEN EXISTS (SELECT 1 FROM missions m WHERE m.id = s.mission_id AND m.state = 'OPEN')
    ELSE EXISTS (SELECT 1 FROM deployments d WHERE d.id = s.deployment_id AND (d.state = 'PLANNED'
        OR d.state = 'STARTED' AND EXISTS (SELECT 1 FROM deployment_items i WHERE i.deployment_id = d.id AND i.state = 'PENDING')))
END;

-- Räume, deren Lage gerade erst zu Ende gegangen ist, schließen gleich nach dem Update.
INSERT INTO jobs (type, ref_id, run_at)
SELECT 'staging.close', s.id, now() FROM staging_areas s
WHERE s.user_id IS NULL AND NOT EXISTS (SELECT 1 FROM staging_links l WHERE l.staging_id = s.id);

-- Die Prüfung, dass genau Besitzer oder geplante Lage gesetzt ist, fällt mit der Spalte weg.
ALTER TABLE staging_areas DROP COLUMN deployment_id, DROP COLUMN mission_id,
    -- Bleibt, bis das Team ihn auflöst, auch wenn keine Lage mehr dazugehört.
    ADD COLUMN keep boolean NOT NULL DEFAULT false;
