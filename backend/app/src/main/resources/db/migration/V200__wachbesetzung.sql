-- Ein Raum an einer leeren Wache. Ohne die Wache bleibt er stehen, bis sein Job ihn auflöst und die Fahrzeuge heimschickt.
ALTER TABLE staging_areas ADD COLUMN covers_id bigint UNIQUE REFERENCES buildings ON DELETE SET NULL;
