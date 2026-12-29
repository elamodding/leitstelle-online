-- Was nach dem laufenden Lehrgang kommt. Ohne Folgelehrgang fährt die Person heim. Der Preis ist der, den der Spieler gesehen hat.
ALTER TABLE personnel ADD COLUMN follow_up_id bigint REFERENCES trainings ON DELETE SET NULL;
ALTER TABLE personnel ADD COLUMN follow_up_price bigint;
