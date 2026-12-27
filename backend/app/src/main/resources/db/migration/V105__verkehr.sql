-- Staus und Sperrungen, gleich für alle Spieler einer Gegend
CREATE TABLE traffic_events (
    id      bigserial PRIMARY KEY,
    kind    text             NOT NULL CHECK (kind IN ('JAM', 'CLOSURE')),
    lat     double precision NOT NULL,
    lon     double precision NOT NULL,
    -- Meter um die Stelle, in denen der Verkehr steht
    radius  integer          NOT NULL,
    street  text             NOT NULL,
    ends_at timestamptz      NOT NULL
);

-- Festgenommene, die verletzt sind: Eine Streife fährt mit ins Krankenhaus.
ALTER TABLE mission_persons ADD COLUMN detained boolean NOT NULL DEFAULT false;
