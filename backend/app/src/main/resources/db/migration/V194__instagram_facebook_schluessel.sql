-- Neue Apps bei Meta bekommen Schlüssel über „Unified Login“. Sie gelten für die Schnittstelle von Facebook und laufen meist nie ab.
ALTER TABLE discord_instagram ADD COLUMN facebook boolean NOT NULL DEFAULT false;
ALTER TABLE discord_instagram ALTER COLUMN expires_at DROP NOT NULL;
ALTER TABLE discord_instagram ALTER COLUMN renew_at DROP NOT NULL;
