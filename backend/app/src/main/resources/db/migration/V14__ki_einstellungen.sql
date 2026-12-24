-- Zugang zur KI, eingerichtet im Admin-Bereich oder mit leitstelle-live ai. Ohne Zeile gelten die Werte der .env,
-- eine Zeile mit leerem Schlüssel heißt „abgeschaltet“.
CREATE TABLE ai_settings (
    id boolean PRIMARY KEY DEFAULT true CHECK (id),
    api_key text NOT NULL,
    model text NOT NULL,
    url text NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);
