-- Mobiler Behandlungsplatz: Ab post_at steht der Platz dieses Fahrzeugs an seiner Einsatzstelle.
ALTER TABLE vehicles ADD COLUMN post_at timestamptz;
-- Übergebene Patienten belegen dort bis leaves_at einen Platz.
ALTER TABLE mission_persons ADD COLUMN post_id bigint REFERENCES vehicles (id) ON DELETE SET NULL;
ALTER TABLE mission_persons ADD COLUMN post_paid boolean NOT NULL DEFAULT false;
CREATE INDEX mission_persons_post ON mission_persons (post_id) WHERE post_id IS NOT NULL;

UPDATE vehicle_types t SET capabilities_json = t.capabilities_json || jsonb_build_object('treatmentPlaces', p.places)
FROM (VALUES ('gw-san', 6), ('bw-behandlung', 10), ('mtf-behandlung', 12)) AS p(key, places)
WHERE t.key = p.key AND NOT jsonb_exists(t.capabilities_json, 'treatmentPlaces');
