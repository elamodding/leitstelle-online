-- Lehrgänge bauen aufeinander auf. Neue Installationen bekommen die Voraussetzungen aus seed/trainings.json.
ALTER TABLE trainings ADD COLUMN requires_json jsonb NOT NULL DEFAULT '[]';
UPDATE trainings t SET requires_json = jsonb_build_array(n.requires) FROM (VALUES
    ('zugfuehrer', 'agt'), ('elw2-fuehrung', 'zugfuehrer'), ('gefahrgut', 'agt'), ('hoehenrettung', 'agt'), ('taucher', 'agt'),
    ('werkfeuerwehr', 'agt'), ('flugfeldloesch', 'agt'), ('bahnrettung', 'agt'), ('analytische-task-force', 'gefahrgut'),
    ('fw-verpflegungseinheit', 'verpflegungshelfer'), ('notarzt', 'notfallsanitaeter'), ('lna', 'notarzt'),
    ('orgl', 'notfallsanitaeter'), ('intensivtransport', 'notfallsanitaeter'), ('luftrettung', 'notfallsanitaeter'),
    ('einsatzfuehrung', 'dienstgruppenleitung'), ('autobahnpolizei', 'verkehrsunfallaufnahme'),
    ('fuehrung-kommunikation', 'thw-zugfuehrung'), ('kranfuehrer', 'schwere-bergung'),
    ('logistik-verpflegung', 'thw-verpflegungshelfer'), ('seenot-einsatzleitung', 'seenot-bootsfuehrung')) AS n (key, requires)
WHERE t.key = n.key AND EXISTS (SELECT 1 FROM trainings r WHERE r.key = n.requires);

-- Vor dem Unterricht liegt die Anmeldung. Laufende Lehrgänge sind schon im Unterricht.
ALTER TABLE courses ADD COLUMN starts_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE courses ADD COLUMN shared boolean NOT NULL DEFAULT false;

-- So viele Lehrsäle dürfen andere Mitglieder des Verbunds belegen, und was ein Teilnehmer aus dem Verbund die Schule bringt.
ALTER TABLE buildings ADD COLUMN shared_rooms int NOT NULL DEFAULT 0 CHECK (shared_rooms >= 0);
ALTER TABLE buildings ADD COLUMN course_fee bigint NOT NULL DEFAULT 0 CHECK (course_fee >= 0);
CREATE INDEX buildings_shared_rooms_ix ON buildings (user_id) WHERE shared_rooms > 0;

-- Was ein Teilnehmer bezahlt hat, damit eine Absage alles erstattet. Die Gebühr bekommt der Besitzer der Schule am Ende.
ALTER TABLE courses ADD COLUMN cost bigint NOT NULL DEFAULT 0;
ALTER TABLE courses ADD COLUMN fee bigint NOT NULL DEFAULT 0;

-- Ein Lehrgang mit Teilnehmern aus dem Verbund läuft weiter, wenn das Konto des Veranstalters gelöscht wird.
ALTER TABLE courses ALTER COLUMN user_id DROP NOT NULL;
ALTER TABLE courses DROP CONSTRAINT courses_user_id_fkey;
ALTER TABLE courses ADD CONSTRAINT courses_user_id_fkey FOREIGN KEY (user_id) REFERENCES users ON DELETE SET NULL;
