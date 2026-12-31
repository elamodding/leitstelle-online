-- Gerät und Messung hängen an der Nachricht, mit der sie kamen. So stehen sie auch auf Discord.
ALTER TABLE ticket_messages ADD COLUMN tech_json jsonb;
UPDATE ticket_messages m SET tech_json = t.tech_json FROM tickets t
WHERE t.id = m.ticket_id AND t.tech_json IS NOT NULL AND m.id = (SELECT min(id) FROM ticket_messages WHERE ticket_id = t.id);

-- Hat der Bot die Rolle „Support“ wegen des Teamrangs vergeben? Nur dann nimmt er sie wieder weg.
ALTER TABLE discord_links ADD COLUMN support boolean NOT NULL DEFAULT false;
ALTER TABLE discord_leftovers ADD COLUMN support boolean NOT NULL DEFAULT false;
CREATE OR REPLACE FUNCTION discord_link_gone() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO discord_leftovers (kind, discord_id, support) VALUES ('MEMBER', OLD.discord_id, OLD.support)
    ON CONFLICT (kind, discord_id) DO UPDATE SET support = discord_leftovers.support OR excluded.support;
    RETURN NULL;
END $$;

-- Flugfeldlöschfahrzeug und Rettungstreppe gehen auf jeder Feuerwache, nicht mehr nur auf jeder zehnten.
UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE WHEN x ->> 'key' = 'flughafenfeuerwehr' THEN x - 'perBuildings' ELSE x END ORDER BY n)
    FROM jsonb_array_elements(extensions_json) WITH ORDINALITY e(x, n))
WHERE key = 'feuerwache' AND extensions_json @> '[{"key": "flughafenfeuerwehr"}]';
