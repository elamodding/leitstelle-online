-- Eigene Videos und YouTube-Links der Spieler für das Fenster über der Karte.
CREATE TABLE player_videos (
    id         uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    name       text        NOT NULL,
    -- Nur bei YouTube gesetzt, dann gibt es keine Datei.
    youtube_id text,
    -- YouTube Shorts sind hochkant.
    portrait   boolean     NOT NULL DEFAULT false,
    media_type text        NOT NULL DEFAULT '',
    bytes      integer     NOT NULL DEFAULT 0,
    ready      boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, youtube_id)
);

CREATE TABLE player_video_parts (
    video_id uuid    NOT NULL REFERENCES player_videos ON DELETE CASCADE,
    start    integer NOT NULL,
    data     bytea   NOT NULL,
    PRIMARY KEY (video_id, start)
);
-- Videos sind schon gepackt, noch einmal packen kostet nur Zeit. So lassen sie sich auch in Abschnitten lesen.
ALTER TABLE player_video_parts ALTER COLUMN data SET STORAGE EXTERNAL;

-- Wer das Video-Fenster abgeschaltet hat, bekommt auch die neuen Quellen nicht ungefragt.
INSERT INTO game_settings (key, value_json) SELECT neu.key, 'false' FROM game_settings g, (VALUES ('feature.playerVideos'), ('feature.youtubeVideos')) AS neu (key)
WHERE g.key = 'feature.videoWindow' AND g.value_json = 'false';
