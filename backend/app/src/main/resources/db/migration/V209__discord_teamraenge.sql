-- Auf Discord hängen Rechte und Kanäle des Teams jetzt an den Teamrängen. Die Rollen „Leitung“, „Moderation“ und „Support“ löscht der Bot
-- selbst, sobald die Teamränge ihre Rechte haben.
CREATE OR REPLACE FUNCTION discord_link_gone() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO discord_leftovers (kind, discord_id) VALUES ('MEMBER', OLD.discord_id) ON CONFLICT DO NOTHING;
    RETURN NULL;
END $$;
ALTER TABLE discord_links DROP COLUMN support;
ALTER TABLE discord_leftovers DROP COLUMN support;
UPDATE discord_settings SET options_json = options_json #- '{roleNames,staff:lead}' #- '{roleNames,staff:mod}' #- '{roleNames,staff:support}';
