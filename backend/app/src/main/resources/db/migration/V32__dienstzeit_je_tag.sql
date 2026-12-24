-- Jeder Wochentag hat eine eigene Dienstzeit: {"days": [{"day": 1, "from": "06:00", "to": "16:45"}, ...]}, 1 = Montag bis
-- 7 = Sonntag. Fehlende Tage sind dienstfrei. NULL: rund um die Uhr. Liegt das Ende nicht nach dem Beginn, reicht der Dienst
-- in den nächsten Tag.
ALTER TABLE vehicles ADD COLUMN duty_json jsonb;
UPDATE vehicles v SET duty_json = jsonb_build_object('days', (
    SELECT jsonb_agg(jsonb_build_object('day', d, 'from', left(v.duty_from::text, 5), 'to', left(v.duty_to::text, 5)) ORDER BY d)
    FROM (SELECT DISTINCT unnest(v.duty_days) AS d) AS days))
WHERE v.duty_from IS NOT NULL;
ALTER TABLE vehicles DROP CONSTRAINT vehicles_duty_check;
DROP INDEX vehicles_duty_ix;
ALTER TABLE vehicles DROP COLUMN duty_from, DROP COLUMN duty_to, DROP COLUMN duty_days;
CREATE INDEX vehicles_duty_ix ON vehicles (id) WHERE duty_json IS NOT NULL;
