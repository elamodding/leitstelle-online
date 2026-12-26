-- Weitere Schulen, die einen Lehrgang anbieten. Eine Feuerwache darf zum Beispiel ein NEF haben, den Notarzt gab es an der
-- Feuerwehrschule aber nicht. Der SeedLoader ändert vorhandene Lehrgänge nicht.
ALTER TABLE trainings ADD COLUMN also_at_json jsonb NOT NULL DEFAULT '[]';

UPDATE trainings t SET also_at_json = n.schools::jsonb
FROM (VALUES
    ('notfallsanitaeter', '["feuerwehrschule"]'),
    ('notarzt', '["feuerwehrschule"]'),
    ('intensivtransport', '["feuerwehrschule"]'),
    ('orgl', '["feuerwehrschule"]'),
    ('lna', '["feuerwehrschule"]'),
    ('bootsfuehrer', '["feuerwehrschule", "rettungsschule"]'),
    ('rettungstauchen', '["feuerwehrschule", "rettungsschule"]'),
    ('stroemungsrettung', '["feuerwehrschule", "rettungsschule"]'),
    ('sanitaetseinsatz', '["rettungsschule"]')
) AS n (key, schools) WHERE t.key = n.key;
