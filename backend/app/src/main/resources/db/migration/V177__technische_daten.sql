-- Darf das Spiel technische Daten der Geräte eines Spielers speichern? Ohne Zeile wurde er noch nicht gefragt.
CREATE TABLE device_consents (
    user_id     bigint PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    -- NULL, solange er nicht geantwortet hat.
    allowed     boolean,
    asked_at    timestamptz NOT NULL DEFAULT now(),
    answered_at timestamptz,
    CHECK ((allowed IS NULL) = (answered_at IS NULL))
);

-- Nur mit Zustimmung. Wer sie zurücknimmt, dessen Zeilen löscht das Spiel sofort.
CREATE TABLE device_reports (
    user_id    bigint      NOT NULL REFERENCES device_consents ON DELETE CASCADE,
    -- Zufällige Nummer aus dem Browser, damit ein Gerät nicht mehrfach zählt.
    device     uuid        NOT NULL,
    kind       text        NOT NULL CHECK (kind IN ('COMPUTER', 'TABLET', 'PHONE')),
    system     text        NOT NULL,
    browser    text        NOT NULL,
    gpu        text,
    cores      integer,
    -- Gerundet und nach oben begrenzt, genauer verrät es kein Browser.
    memory_gb  double precision,
    width      integer     NOT NULL,
    height     integer     NOT NULL,
    ratio      double precision NOT NULL,
    quality    text        NOT NULL CHECK (quality IN ('high', 'medium', 'low', 'minimal')),
    fps        integer,
    created_at timestamptz NOT NULL DEFAULT now(),
    seen_at    timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, device)
);
CREATE INDEX device_reports_seen_ix ON device_reports (seen_at);
