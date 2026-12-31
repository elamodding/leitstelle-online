-- Ob in der Nachricht auf Discord steht, dass man für den Code verknüpft sein muss. Weicht es ab, ändert der Bot sie.
ALTER TABLE weekly_codes ADD COLUMN linked_only boolean NOT NULL DEFAULT false;

-- Wochencodes nimmt das Spiel nur noch von verknüpften Konten an. Ohne eigenen Wert gilt die neue Vorgabe.
UPDATE discord_settings SET options_json = options_json #- '{life,weeklyCode,linkedOnly}';

-- Jedes Discord-Konto löst einen Code nur einmal ein, auch wer das vor der Pflicht getan hat.
UPDATE weekly_code_uses u SET discord_id = l.discord_id::text FROM discord_links l
WHERE l.user_id = u.user_id AND u.discord_id IS NULL
    AND NOT EXISTS (SELECT 1 FROM weekly_code_uses o WHERE o.code_id = u.code_id AND o.discord_id = l.discord_id::text);
