-- Verbandsevents: In einem Umkreis entstehen eine Zeit lang laufend Einsätze für den ganzen Verbund.
CREATE TABLE alliance_events (
    id          bigserial PRIMARY KEY,
    alliance_id bigint      NOT NULL REFERENCES alliances ON DELETE CASCADE,
    user_id     bigint REFERENCES users ON DELETE SET NULL,
    by_team     boolean     NOT NULL DEFAULT false,
    name        text        NOT NULL,
    lat         double precision NOT NULL,
    lon         double precision NOT NULL,
    radius      integer     NOT NULL,
    cost        bigint      NOT NULL DEFAULT 0,
    started_at  timestamptz NOT NULL,
    ends_at     timestamptz NOT NULL,
    ended_at    timestamptz
);
-- Je Verbund läuft höchstens eines.
CREATE UNIQUE INDEX alliance_events_running ON alliance_events (alliance_id) WHERE ended_at IS NULL;
CREATE INDEX alliance_events_alliance ON alliance_events (alliance_id, id);

ALTER TABLE missions ADD COLUMN alliance_event_id bigint REFERENCES alliance_events ON DELETE SET NULL;
CREATE INDEX missions_alliance_event ON missions (alliance_event_id) WHERE alliance_event_id IS NOT NULL;
ALTER TABLE missions DROP CONSTRAINT missions_special_check;
ALTER TABLE missions ADD CONSTRAINT missions_special_check CHECK (special IN ('ADMIN', 'EVENT', 'TEST', 'ALLIANCE_EVENT'));

-- Wer Großlagen starten darf, darf zunächst auch Events starten.
UPDATE alliance_ranks SET rights = array_append(rights, 'EVENTS') WHERE 'MAJOR' = ANY (rights) AND NOT 'EVENTS' = ANY (rights);
