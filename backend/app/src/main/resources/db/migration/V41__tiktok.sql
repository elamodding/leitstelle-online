-- Nur Videos, die danach entstanden sind, meldet der Bot auf Discord.
ALTER TABLE discord_settings ADD COLUMN tiktok_since timestamptz NOT NULL DEFAULT now();
