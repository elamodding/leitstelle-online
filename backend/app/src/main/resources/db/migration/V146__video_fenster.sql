-- Das Video, das Spieler als Fenster über die Karte legen. Höchstens eines ist fertig, beim Hochladen kommt es in Teilen.
CREATE TABLE window_videos (
    id         uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    name       text        NOT NULL,
    media_type text        NOT NULL,
    bytes      integer     NOT NULL,
    data       bytea       NOT NULL DEFAULT '',
    ready      boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);
-- Ungepackt lassen sich einzelne Abschnitte lesen, ohne alles zu laden.
ALTER TABLE window_videos ALTER COLUMN data SET STORAGE EXTERNAL;
