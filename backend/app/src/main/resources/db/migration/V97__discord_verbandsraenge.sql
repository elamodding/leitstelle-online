-- Rolle des Rangs, die ein Mitglied auf Discord trägt. Alle einmal prüfen, damit jeder seine bekommt.
ALTER TABLE discord_alliance_members ADD COLUMN rank_key text;
-- Löst sich ein Verbund auf, muss der Bot noch wissen, wer die Rolle seines Rangs abgeben muss.
ALTER TABLE discord_alliance_members DROP CONSTRAINT discord_alliance_members_alliance_id_fkey;
UPDATE discord_alliance_members SET checked = false;
