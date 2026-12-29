-- Zugang zum offiziellen Instagram-Account für Meldungen auf Discord. Ohne Zeile ist keiner verbunden.
CREATE TABLE discord_instagram (
    id boolean PRIMARY KEY DEFAULT true CHECK (id),
    token text NOT NULL,
    account_id text NOT NULL,
    name text NOT NULL,
    -- Nur Beiträge, die danach entstanden sind, meldet der Bot.
    since timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL,
    renew_at timestamptz NOT NULL
);
