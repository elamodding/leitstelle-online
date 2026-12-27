-- Das Video, das Spieler als Fenster über die Karte legen. Höchstens eines ist fertig.
CREATE TABLE window_videos (
    id         uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    name       text        NOT NULL,
    media_type text        NOT NULL,
    bytes      integer     NOT NULL,
    ready      boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);
-- In den Teilen, in denen es hochgeladen wurde.
CREATE TABLE window_video_parts (
    video_id uuid    NOT NULL REFERENCES window_videos ON DELETE CASCADE,
    start    integer NOT NULL,
    data     bytea   NOT NULL,
    PRIMARY KEY (video_id, start)
);
