-- Der Bot erinnert Verknüpfte per Direktnachricht, wenn sie länger nicht gespielt haben, je Pause einmal.
ALTER TABLE users ADD COLUMN discord_away boolean NOT NULL DEFAULT true;
ALTER TABLE discord_links ADD COLUMN away_sent_at timestamptz, ADD COLUMN away_count integer NOT NULL DEFAULT 0, ADD COLUMN away_arrived boolean NOT NULL DEFAULT false;
