-- Dienstzeit eines Fahrzeugs in deutscher Ortszeit. Ohne Angabe rund um die Uhr. Endet sie nicht nach dem Beginn, reicht sie
-- in den nächsten Tag. duty_days: Tage, an denen der Dienst beginnt, 1 = Montag bis 7 = Sonntag.
ALTER TABLE vehicles ADD COLUMN duty_from time;
ALTER TABLE vehicles ADD COLUMN duty_to time;
ALTER TABLE vehicles ADD COLUMN duty_days int[];
ALTER TABLE vehicles ADD CONSTRAINT vehicles_duty_check CHECK (
    duty_from IS NULL AND duty_to IS NULL AND duty_days IS NULL
    OR duty_from IS NOT NULL AND duty_to IS NOT NULL AND duty_days IS NOT NULL AND duty_from <> duty_to AND cardinality(duty_days) BETWEEN 1 AND 7);
CREATE INDEX vehicles_duty_ix ON vehicles (id) WHERE duty_from IS NOT NULL;
