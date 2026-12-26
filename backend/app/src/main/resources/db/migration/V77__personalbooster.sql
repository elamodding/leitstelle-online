-- Booster für die Personalgewinnung: Werbung, die während der Laufzeit beginnt, ist schneller fertig und bringt mehr Leute.
ALTER TABLE boosters DROP CONSTRAINT boosters_kind_check,
    ADD CONSTRAINT boosters_kind_check CHECK (kind IN ('SPEED', 'WORK', 'CREDITS', 'BUILD', 'TRAINING', 'STAFF'));
