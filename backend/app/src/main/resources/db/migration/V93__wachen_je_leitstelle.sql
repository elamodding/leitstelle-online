-- Jede Wache gehört zu einer Leitstelle. Ohne Eintrag ist es die nächste, in der Disponenten arbeiten.
ALTER TABLE buildings ADD COLUMN center_id BIGINT REFERENCES buildings (id) ON DELETE SET NULL;
CREATE INDEX buildings_center_idx ON buildings (center_id) WHERE center_id IS NOT NULL;

-- Leitstelle, deren Disponent den Einsatz übernommen hat. Bei älteren Einsätzen kommen alle Wachen in Frage.
ALTER TABLE missions ADD COLUMN center_id BIGINT REFERENCES buildings (id) ON DELETE SET NULL;
CREATE INDEX missions_center_idx ON missions (center_id, dispatched_at) WHERE center_id IS NOT NULL;
