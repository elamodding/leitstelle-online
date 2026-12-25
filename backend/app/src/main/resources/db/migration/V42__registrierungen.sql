-- Nur Registrierungen danach meldet der Bot dem Team auf Discord.
ALTER TABLE discord_settings ADD COLUMN signups_since timestamptz NOT NULL DEFAULT now();
