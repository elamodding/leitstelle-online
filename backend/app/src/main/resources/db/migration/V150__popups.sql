-- Nachrichten des Teams, die im Spiel als Fenster aufgehen, je Spieler einmal.
CREATE TABLE popups (
    id          bigserial   PRIMARY KEY,
    title       text        NOT NULL,
    text        text        NOT NULL,
    level       text        NOT NULL CHECK (level IN ('INFO', 'WARNING')),
    -- Knopf mit Link, beides oder nichts.
    button      text,
    link        text,
    audience    text        NOT NULL CHECK (audience IN ('ALL', 'ALLIANCE', 'LEVEL')),
    alliance_id bigint      REFERENCES alliances ON DELETE CASCADE,
    rank_from   bigint      REFERENCES player_ranks,
    rank_to     bigint      REFERENCES player_ranks,
    start_at    timestamptz NOT NULL,
    end_at      timestamptz NOT NULL,
    -- Steigt, wenn sie allen noch einmal gezeigt wird. So geht sie auch bei Spielern auf, die gerade online sind.
    round       integer     NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK (end_at > start_at),
    CHECK ((button IS NULL) = (link IS NULL)),
    CHECK (audience <> 'ALLIANCE' OR alliance_id IS NOT NULL),
    CHECK (audience <> 'LEVEL' OR rank_from IS NOT NULL OR rank_to IS NOT NULL)
);
CREATE INDEX popups_time_ix ON popups (end_at);

CREATE TABLE popup_reads (
    popup_id bigint      NOT NULL REFERENCES popups ON DELETE CASCADE,
    user_id  bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    read_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (popup_id, user_id)
);
CREATE INDEX popup_reads_user_ix ON popup_reads (user_id);
