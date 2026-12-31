-- Gruß des Teams zum Jahreswechsel, je Jahr höchstens einer.
ALTER TABLE popups ADD COLUMN new_year integer UNIQUE;
