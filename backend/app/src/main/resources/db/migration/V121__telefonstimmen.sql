-- Zugang zu ElevenLabs für die Stimmen am Telefon, eingerichtet im Admin-Bereich. Ohne Zeile spricht der Browser des Spielers.
CREATE TABLE speech_settings (
    id boolean PRIMARY KEY DEFAULT true CHECK (id),
    api_key text NOT NULL,
    model text NOT NULL,
    voices_json jsonb NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- Fertige Aufnahmen. Der gleiche Satz in der gleichen Stimme kostet nur einmal.
CREATE TABLE speech_clips (
    hash text PRIMARY KEY,
    audio bytea NOT NULL,
    used_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX speech_clips_used ON speech_clips (used_at);

-- Verbrauchte Zeichen je Monat
CREATE TABLE speech_usage (
    month date PRIMARY KEY,
    characters bigint NOT NULL
);
