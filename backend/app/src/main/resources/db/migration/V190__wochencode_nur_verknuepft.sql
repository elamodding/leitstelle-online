-- Ob in der Nachricht auf Discord steht, dass man für den Code verknüpft sein muss. Weicht es ab, ändert der Bot sie.
ALTER TABLE weekly_codes ADD COLUMN linked_only boolean NOT NULL DEFAULT false;

-- Wochencodes nimmt das Spiel nur noch von verknüpften Konten an. Ohne eigenen Wert gilt die neue Vorgabe.
UPDATE discord_settings SET options_json = options_json #- '{life,weeklyCode,linkedOnly}';
